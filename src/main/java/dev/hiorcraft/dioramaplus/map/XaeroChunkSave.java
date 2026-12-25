package dev.hiorcraft.dioramaplus.map;

import dev.diorama.data.ChunkSave;
import dev.diorama.data.ChunkTags;
import dev.diorama.data.SavedChunk;
import dev.hiorcraft.dioramaplus.DioramaPlus;
import dev.hiorcraft.dioramaplus.xaero.XaeroMaps;
import dev.hiorcraft.dioramaplus.xaero.XaeroRegion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/**
 * Eine Karte von Xaero's World Map als Quelle für Dioramas Füllen aus dem Spielstand. Xaero's
 * kennt pro Spalte nur den obersten Block, seine Höhe und was Durchsichtiges darüber liegt.
 * Daraus wird hier ein Chunk gebaut, den Diorama wie einen gespeicherten zeichnet: die Spalte
 * wird nach unten aufgefüllt, damit Hänge Seitenflächen haben, und Wasser steht bis zu seiner
 * Oberfläche. Was unter der Oberfläche wirklich ist, weiß die Karte nicht.
 *
 * <p>Diorama liest von mehreren Threads, deshalb ist alles Lesende {@code synchronized}.
 */
public final class XaeroChunkSave implements ChunkSave {
	/** Regionen im Speicher: die gerade gezeichnete und die um sie herum. */
	private static final int CACHED_REGIONS = 9;
	private static final int CACHED_CHUNKS = 1024;
	/** Wie tief eine Spalte höchstens aufgefüllt wird. */
	private static final int MAX_FILL = 96;
	/** So viel tiefer als der tiefste Punkt des Chunks, für Hänge zum Nachbarchunk. */
	private static final int FILL_MARGIN = 6;

	private static final Map<String, String> RENAMED = Map.of(
		"minecraft:grass", "minecraft:short_grass",
		"minecraft:grass_path", "minecraft:dirt_path",
		"minecraft:chain", "minecraft:iron_chain"
	);

	private final Level level;
	private final Path folder;
	private final BooleanSupplier open;
	private final int minY;
	private final int maxY;
	private final BlockState ground;
	private volatile boolean closed;

	private final Map<Long, Path> files = new HashMap<>();
	private final Map<Long, XaeroRegion> regions = new LinkedHashMap<>(16, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, XaeroRegion> eldest) {
			return this.size() > CACHED_REGIONS;
		}
	};
	private final Map<Long, Optional<SavedChunk>> chunks = new LinkedHashMap<>(256, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Optional<SavedChunk>> eldest) {
			return this.size() > CACHED_CHUNKS;
		}
	};
	private final Map<XaeroRegion.State, BlockState> states = new HashMap<>();
	private final Map<String, Optional<Holder<Biome>>> biomes = new HashMap<>();
	private int unreadable;

	/** {@code open}: ob die Karte, für die gelesen wird, noch die offene ist. */
	public XaeroChunkSave(Level level, Path folder, BooleanSupplier open) {
		this.level = level;
		this.folder = folder;
		this.open = open;
		this.minY = level.getMinY();
		this.maxY = this.minY + level.getHeight() - 1;
		this.ground = level.dimension() == Level.NETHER ? Blocks.NETHERRACK.defaultBlockState()
			: level.dimension() == Level.END ? Blocks.END_STONE.defaultBlockState()
			: Blocks.GRASS_BLOCK.defaultBlockState();
	}

	public Path folder() {
		return this.folder;
	}

	@Override
	public Level level() {
		return this.level;
	}

	@Override
	public boolean isOpen() {
		return !this.closed && this.open.getAsBoolean();
	}

	@Override
	public synchronized Map<Long, int[]> scan() {
		Map<Long, int[]> times = new HashMap<>();
		this.files.clear();
		try {
			for (Path file : XaeroMaps.regionFiles(this.folder)) {
				int[] at = XaeroRegion.coordinates(file.getFileName().toString());
				long key = regionKey(at[0], at[1]);
				this.files.put(key, file);
				// Welche Chunks die Datei hat, steht erst fest, wenn sie gelesen ist; bis dahin
				// gelten alle als da. Einer, den es nicht gibt, ist für Diorama erledigt.
				int[] region = new int[1024];
				Arrays.fill(region, Math.max(1, (int) (Files.getLastModifiedTime(file).toMillis() / 1000)));
				times.put(key, region);
			}
		} catch (IOException | RuntimeException e) {
			DioramaPlus.LOGGER.warn("Die Xaero-Karte in {} lässt sich nicht auflisten", this.folder, e);
		}
		return times;
	}

	@Override
	public synchronized ChunkTags.Summary summary(int chunkX, int chunkZ) {
		SavedChunk chunk = this.read(chunkX, chunkZ);
		return chunk == null ? null : ChunkTags.summaryOf(chunk.surface(), chunk.solid());
	}

	@Override
	public synchronized int top(int chunkX, int chunkZ) {
		SavedChunk chunk = this.read(chunkX, chunkZ);
		if (chunk == null) {
			return Integer.MIN_VALUE;
		}
		int top = Integer.MIN_VALUE;
		for (int y : chunk.surface()) {
			top = Math.max(top, y);
		}
		return top;
	}

	@Override
	public synchronized SavedChunk read(int chunkX, int chunkZ) {
		if (this.closed) {
			throw new Late("Der Import wurde beendet");
		}
		long key = ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
		Optional<SavedChunk> known = this.chunks.get(key);
		if (known != null) {
			return known.orElse(null);
		}
		XaeroRegion region = this.region(chunkX >> 5, chunkZ >> 5);
		XaeroRegion.Chunk from = region == null ? null : region.chunk(chunkX, chunkZ);
		SavedChunk chunk = null;
		if (from != null) {
			try {
				chunk = this.build(chunkX, chunkZ, region, from);
			} catch (RuntimeException e) {
				DioramaPlus.LOGGER.warn("Chunk {}, {} der Xaero-Karte lässt sich nicht umsetzen", chunkX, chunkZ, e);
			}
		}
		this.chunks.put(key, Optional.ofNullable(chunk));
		return chunk;
	}

	private XaeroRegion region(int regionX, int regionZ) {
		long key = regionKey(regionX, regionZ);
		if (this.regions.containsKey(key)) {
			return this.regions.get(key);
		}
		Path file = this.files.get(key);
		XaeroRegion region = null;
		if (file != null) {
			try {
				region = XaeroRegion.read(file);
			} catch (IOException | RuntimeException e) {
				if (this.unreadable++ < 10) {
					DioramaPlus.LOGGER.warn("Die Xaero-Region {} lässt sich nicht lesen: {}", file, e.toString());
				}
			}
		}
		this.regions.put(key, region);
		return region;
	}

	@SuppressWarnings("unchecked")
	private SavedChunk build(int chunkX, int chunkZ, XaeroRegion region, XaeroRegion.Chunk from) {
		int count = this.level.getSectionsCount();
		int minSection = this.level.getMinSectionY();
		PalettedContainer<BlockState>[] sections = new PalettedContainer[count];
		int[] surface = new int[256];
		int[] solid = new int[256];
		Arrays.fill(surface, this.minY - 1);
		Arrays.fill(solid, this.minY - 1);

		BlockState[] tops = new BlockState[256];
		int lowest = Integer.MAX_VALUE;
		boolean any = false;
		for (int i = 0; i < 256; i++) {
			BlockState state = this.state(region.state(from.state()[i]));
			if (state.isAir()) {
				continue;
			}
			tops[i] = state;
			any = true;
			lowest = Math.min(lowest, Math.clamp(from.height()[i], this.minY, this.maxY));
		}
		if (!any) {
			return null;
		}
		for (int i = 0; i < 256; i++) {
			BlockState state = tops[i];
			if (state == null) {
				continue;
			}
			int x = i & 15;
			int z = i >> 4;
			int height = Math.clamp(from.height()[i], this.minY, this.maxY);
			int[] overlays = from.overlays()[i];
			boolean underFluid = overlays != null && overlays.length > 0 && !this.state(region.state(overlays[overlays.length - 1])).getFluidState().isEmpty();

			// Der oberste Block und was unter ihm liegen dürfte.
			this.set(sections, minSection, x, height, z, state);
			BlockState below;
			int from1 = height - 1;
			if (state.getBlock() instanceof LeavesBlock) {
				// Eine Baumkrone: ein paar Blätter, darunter der Boden.
				for (int y = height - 1; y >= Math.max(this.minY, height - 2); y--) {
					this.set(sections, minSection, x, y, z, state);
				}
				from1 = height - 5;
				below = this.ground;
			} else if (!state.getFluidState().isEmpty()) {
				below = state;
			} else if (!state.isSolidRender()) {
				below = state.is(Blocks.SNOW) ? Blocks.SNOW_BLOCK.defaultBlockState() : underFluid ? Blocks.SAND.defaultBlockState() : this.ground;
			} else if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND)) {
				below = Blocks.DIRT.defaultBlockState();
			} else {
				below = state;
			}
			// Unter einer Krone so tief, dass überhaupt Boden da ist.
			int bottom = Math.max(this.minY, Math.max(height - MAX_FILL, Math.min(from1 - 2, lowest - FILL_MARGIN)));
			for (int y = from1; y >= bottom; y--) {
				this.set(sections, minSection, x, y, z, below);
			}

			// Die Überzüge, von oben nach unten: jeder ein Block, eine Flüssigkeit ganz unten füllt bis zum Boden.
			int top = height;
			if (overlays != null && overlays.length > 0) {
				top = Math.clamp(Math.max(from.top()[i], height + overlays.length), this.minY, this.maxY);
				int y = top;
				for (int k = 0; k < overlays.length && y > height; k++) {
					BlockState overlay = this.state(region.state(overlays[k]));
					if (overlay.isAir()) {
						continue;
					}
					boolean last = k == overlays.length - 1;
					if (last && !overlay.getFluidState().isEmpty()) {
						for (; y > height; y--) {
							this.set(sections, minSection, x, y, z, overlay);
						}
					} else {
						this.set(sections, minSection, x, y--, z, overlay);
					}
				}
			}
			surface[i] = top;
			solid[i] = height;
		}

		PalettedContainerRO<Holder<Biome>>[] biomes = new PalettedContainerRO[count];
		Arrays.fill(biomes, this.biomes(region, from));
		return new SavedChunk(chunkX, chunkZ, true, sections, biomes, new DataLayer[count], new DataLayer[count], surface, solid);
	}

	private void set(PalettedContainer<BlockState>[] sections, int minSection, int x, int y, int z, BlockState state) {
		int section = (y >> 4) - minSection;
		if (section < 0 || section >= sections.length) {
			return;
		}
		if (sections[section] == null) {
			sections[section] = this.level.palettedContainerFactory().createForBlockStates();
		}
		sections[section].getAndSetUnchecked(x, y & 15, z, state);
	}

	/** Ein Behälter für alle Abschnitte: die Karte kennt ein Biom pro Spalte, nicht pro Höhe. */
	private PalettedContainerRO<Holder<Biome>> biomes(XaeroRegion region, XaeroRegion.Chunk from) {
		PalettedContainer<Holder<Biome>> biomes = this.level.palettedContainerFactory().createForBiomes();
		Holder<Biome> fallback = biomes.get(0, 0, 0);
		for (int i = 0; i < 256; i++) {
			int index = from.biome()[i];
			Holder<Biome> biome = index < 0 ? null : this.biome(region.biomes().get(index));
			if (biome == null || biome == fallback) {
				continue;
			}
			for (int y = 0; y < 16; y++) {
				biomes.getAndSetUnchecked(i & 15, y, i >> 4, biome);
			}
		}
		return biomes;
	}

	private Holder<Biome> biome(String name) {
		return this.biomes.computeIfAbsent(name, n -> {
			Identifier id = Identifier.tryParse(n);
			if (id == null || n.isEmpty()) {
				return Optional.empty();
			}
			return this.level.registryAccess().lookupOrThrow(Registries.BIOME).get(id).map(holder -> (Holder<Biome>) holder);
		}).orElse(null);
	}

	private BlockState state(XaeroRegion.State from) {
		return this.states.computeIfAbsent(from, XaeroChunkSave::resolve);
	}

	/** Der Blockzustand dieses Spiels; ein Block, den es nicht (mehr) gibt, wird Stein. */
	private static BlockState resolve(XaeroRegion.State from) {
		Identifier id = Identifier.tryParse(RENAMED.getOrDefault(from.name(), from.name()));
		Optional<Block> block = id == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(id);
		if (block.isEmpty()) {
			return Blocks.STONE.defaultBlockState();
		}
		BlockState state = block.get().defaultBlockState();
		for (Map.Entry<String, String> entry : from.properties().entrySet()) {
			Property<?> property = block.get().getStateDefinition().getProperty(entry.getKey());
			if (property != null) {
				state = with(state, property, entry.getValue());
			}
		}
		return state;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
		Optional<T> parsed = property.getValue(value);
		return parsed.isPresent() ? state.setValue(property, parsed.get()) : state;
	}

	@Override
	public void forgetTops(long region) {
	}

	@Override
	public synchronized void clear() {
		this.chunks.clear();
	}

	@Override
	public void close() {
		this.closed = true;
	}

	@Override
	public boolean serverBehind() {
		return false;
	}

	private static long regionKey(int regionX, int regionZ) {
		return ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
	}
}
