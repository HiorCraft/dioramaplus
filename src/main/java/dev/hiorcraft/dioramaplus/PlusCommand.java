package dev.hiorcraft.dioramaplus;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.hiorcraft.dioramaplus.drawing.ChatShare;
import dev.hiorcraft.dioramaplus.drawing.DrawingPack;
import dev.hiorcraft.dioramaplus.drawing.DrawingShare;
import dev.hiorcraft.dioramaplus.map.MapImport;
import dev.hiorcraft.dioramaplus.xaero.XaeroMaps;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * {@code /dioramaplus import [<Karte> | stop]}, {@code /dioramaplus drawings export [<Name>]},
 * {@code /dioramaplus drawings import <Name> | clipboard} {@code /dioramaplus levelid [ignore | use]} und
 * {@code /dioramaplus waypointlabels [off | name | name_distance | distance]},
 * {@code /dioramaplus waypointstyle [pin | square | banner]},
 * {@code /dioramaplus radaroutline [on | off]}, {@code /dioramaplus maprain [on | off]}.
 */
final class PlusCommand {
	private PlusCommand() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommands.literal(DioramaPlus.MOD_ID)
			.then(ClientCommands.literal("import")
				.executes(context -> list(context.getSource()))
				.then(ClientCommands.literal("stop").executes(context -> stop(context.getSource())))
				.then(ClientCommands.argument("map", StringArgumentType.greedyString())
					.suggests((context, builder) -> {
						for (XaeroMaps.Found map : MapImport.available(Minecraft.getInstance())) {
							builder.suggest(map.id());
						}
						return builder.buildFuture();
					})
					.executes(context -> start(context.getSource(), StringArgumentType.getString(context, "map")))))
			.then(ClientCommands.literal("drawings")
				.then(ClientCommands.literal("export")
					.executes(context -> exportDrawings(context.getSource(), null))
					.then(ClientCommands.argument("name", StringArgumentType.greedyString())
						.executes(context -> exportDrawings(context.getSource(), StringArgumentType.getString(context, "name")))))
				.then(ClientCommands.literal("share")
					.then(ClientCommands.argument("player", StringArgumentType.word())
						.suggests((context, builder) -> {
							Minecraft mc = Minecraft.getInstance();
							if (mc.getConnection() != null && mc.player != null) {
								for (net.minecraft.client.multiplayer.PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
									if (!info.getProfile().id().equals(mc.player.getUUID())) {
										builder.suggest(info.getProfile().name());
									}
								}
							}
							return builder.buildFuture();
						})
						.executes(context -> shareDrawings(context.getSource(), StringArgumentType.getString(context, "player"), 1))
						.then(ClientCommands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 50))
							.executes(context -> shareDrawings(context.getSource(), StringArgumentType.getString(context, "player"),
								com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "count"))))))
				.then(ClientCommands.literal("accept")
					.then(ClientCommands.argument("id", StringArgumentType.word())
						.suggests((context, builder) -> {
							ChatShare.offers().forEach(builder::suggest);
							return builder.buildFuture();
						})
						.executes(context -> acceptDrawings(context.getSource(), StringArgumentType.getString(context, "id")))))
				.then(ClientCommands.literal("import")
					.then(ClientCommands.literal("clipboard").executes(context -> importDrawings(context.getSource(), null)))
					.then(ClientCommands.argument("name", StringArgumentType.greedyString())
						.suggests((context, builder) -> {
							DrawingShare.files().forEach(builder::suggest);
							return builder.buildFuture();
						})
						.executes(context -> importDrawings(context.getSource(), StringArgumentType.getString(context, "name"))))))
			.then(ClientCommands.literal("waypointlabels")
				.executes(context -> lookLabels(context.getSource(), null))
				.then(ClientCommands.literal("off").executes(context -> lookLabels(context.getSource(), LookLabels.Mode.OFF)))
				.then(ClientCommands.literal("name").executes(context -> lookLabels(context.getSource(), LookLabels.Mode.NAME)))
				.then(ClientCommands.literal("name_distance").executes(context -> lookLabels(context.getSource(), LookLabels.Mode.NAME_DISTANCE)))
				.then(ClientCommands.literal("distance").executes(context -> lookLabels(context.getSource(), LookLabels.Mode.DISTANCE))))
			.then(ClientCommands.literal("waypointstyle")
				.executes(context -> waypointStyle(context.getSource(), null))
				.then(ClientCommands.literal("pin").executes(context -> waypointStyle(context.getSource(), PlusConfig.WaypointStyle.PIN)))
				.then(ClientCommands.literal("square").executes(context -> waypointStyle(context.getSource(), PlusConfig.WaypointStyle.SQUARE)))
				.then(ClientCommands.literal("banner").executes(context -> waypointStyle(context.getSource(), PlusConfig.WaypointStyle.BANNER))))
			.then(ClientCommands.literal("radaroutline")
				.executes(context -> radarOutline(context.getSource(), null))
				.then(ClientCommands.literal("on").executes(context -> radarOutline(context.getSource(), true)))
				.then(ClientCommands.literal("off").executes(context -> radarOutline(context.getSource(), false))))
			.then(ClientCommands.literal("maprain")
				.executes(context -> mapRain(context.getSource(), null))
				.then(ClientCommands.literal("on").executes(context -> mapRain(context.getSource(), true)))
				.then(ClientCommands.literal("off").executes(context -> mapRain(context.getSource(), false))))
			.then(ClientCommands.literal("levelid")
				.executes(context -> levelId(context.getSource(), null))
				.then(ClientCommands.literal("ignore").executes(context -> levelId(context.getSource(), true)))
				.then(ClientCommands.literal("use").executes(context -> levelId(context.getSource(), false)))));
	}

	private static int lookLabels(FabricClientCommandSource source, LookLabels.Mode mode) {
		PlusConfig config = PlusConfig.get();
		if (mode != null) {
			config.waypointLookLabel = mode;
			config.save();
		}
		LookLabels.Mode now = config.waypointLookLabel == null ? LookLabels.Mode.OFF : config.waypointLookLabel;
		source.sendFeedback(Component.translatable("dioramaplus.waypointlabels." + now.id()));
		return 1;
	}

	private static int waypointStyle(FabricClientCommandSource source, PlusConfig.WaypointStyle style) {
		PlusConfig config = PlusConfig.get();
		if (style != null) {
			config.waypointStyle = style;
			config.save();
		}
		PlusConfig.WaypointStyle now = config.waypointStyle == null ? PlusConfig.WaypointStyle.PIN : config.waypointStyle;
		source.sendFeedback(Component.translatable("dioramaplus.waypointstyle." + now.name().toLowerCase(java.util.Locale.ROOT)));
		return 1;
	}

	private static int radarOutline(FabricClientCommandSource source, Boolean on) {
		PlusConfig config = PlusConfig.get();
		if (on != null) {
			config.radarOutline = on;
			config.save();
		}
		source.sendFeedback(Component.translatable(config.radarOutline ? "dioramaplus.radaroutline.on" : "dioramaplus.radaroutline.off"));
		return 1;
	}

	private static int mapRain(FabricClientCommandSource source, Boolean on) {
		PlusConfig config = PlusConfig.get();
		if (on != null) {
			config.mapRain = on;
			config.save();
		}
		source.sendFeedback(Component.translatable(config.mapRain ? "dioramaplus.maprain.on" : "dioramaplus.maprain.off"));
		return 1;
	}

	private static int list(FabricClientCommandSource source) {
		Minecraft mc = Minecraft.getInstance();
		MapImport.Status status = MapImport.status();
		if (status != null) {
			source.sendFeedback(Component.translatable("dioramaplus.import.running", status.folder().getFileName().toString(), status.percent(), status.chunksLeft())
				.append(" ").append(button("dioramaplus.import.stop", "/dioramaplus import stop", ChatFormatting.RED)));
			return 1;
		}
		String problem = MapImport.unavailable(mc);
		if (problem != null) {
			source.sendError(Component.translatable(problem));
			return 0;
		}
		List<XaeroMaps.Found> maps = MapImport.available(mc);
		if (maps.isEmpty()) {
			source.sendError(Component.translatable("dioramaplus.import.none"));
			return 0;
		}
		XaeroMaps.Found matching = MapImport.matching(mc, maps);
		source.sendFeedback(Component.translatable("dioramaplus.import.list", maps.size()).withStyle(ChatFormatting.GOLD));
		for (XaeroMaps.Found map : maps) {
			String label = map.name().isEmpty() ? map.id() : map.name() + " (" + map.id() + ")";
			MutableComponent line = Component.literal(" ")
				.append(button("dioramaplus.import.start", "/dioramaplus import " + map.id(), ChatFormatting.GREEN))
				.append(" " + label + " ")
				.append(Component.translatable("dioramaplus.import.size", map.regions(), String.format("%.1f", map.bytes() / 1048576.0)).withStyle(ChatFormatting.GRAY));
			if (map == matching) {
				line.append(" ").append(Component.translatable("dioramaplus.import.matching").withStyle(ChatFormatting.AQUA));
			}
			source.sendFeedback(line);
		}
		return maps.size();
	}

	private static int start(FabricClientCommandSource source, String id) {
		Minecraft mc = Minecraft.getInstance();
		String problem = MapImport.unavailable(mc);
		if (problem != null) {
			source.sendError(Component.translatable(problem));
			return 0;
		}
		for (XaeroMaps.Found map : MapImport.available(mc)) {
			if (map.id().equals(id) || map.name().equals(id)) {
				if (!MapImport.begin(mc, map.folder())) {
					source.sendError(Component.translatable("dioramaplus.import.incompatible"));
					return 0;
				}
				source.sendFeedback(Component.translatable("dioramaplus.import.started", map.id(), map.regions()));
				return 1;
			}
		}
		source.sendError(Component.translatable("dioramaplus.import.unknown", id));
		return 0;
	}

	private static int stop(FabricClientCommandSource source) {
		if (MapImport.cancel(Minecraft.getInstance())) {
			source.sendFeedback(Component.translatable("dioramaplus.import.stopped"));
			return 1;
		}
		source.sendError(Component.translatable("dioramaplus.import.not_running"));
		return 0;
	}

	private static int exportDrawings(FabricClientCommandSource source, String name) {
		Minecraft mc = Minecraft.getInstance();
		DrawingPack pack = DrawingShare.collect(mc);
		if (pack == null) {
			source.sendError(Component.translatable("dioramaplus.drawings.not_ready"));
			return 0;
		}
		if (pack.drawings.isEmpty()) {
			source.sendError(Component.translatable("dioramaplus.drawings.none"));
			return 0;
		}
		String chosen = name != null ? name : "zeichnungen-" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss"));
		java.nio.file.Path file;
		try {
			file = DrawingShare.write(pack, chosen);
		} catch (java.io.IOException | RuntimeException e) {
			DioramaPlus.LOGGER.warn("Die Zeichnungen konnten nicht geschrieben werden", e);
			source.sendError(Component.translatable("dioramaplus.drawings.write_failed"));
			return 0;
		}
		MutableComponent open = Component.literal("[").append(Component.translatable("dioramaplus.drawings.open_folder")).append("]")
			.withStyle(style -> style.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.OpenFile(file.getParent().toString())));
		MutableComponent copy = Component.literal("[").append(Component.translatable("dioramaplus.drawings.copy_code")).append("]")
			.withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent.CopyToClipboard(pack.toCode())));
		source.sendFeedback(Component.translatable("dioramaplus.drawings.exported", pack.drawings.size(), file.getFileName().toString())
			.append(" ").append(copy).append(" ").append(open));
		return pack.drawings.size();
	}

	private static int shareDrawings(FabricClientCommandSource source, String player, int count) {
		Minecraft mc = Minecraft.getInstance();
		if (!player.matches("[A-Za-z0-9_.*]{1,32}")) {
			source.sendError(Component.translatable("dioramaplus.share.bad_player", player));
			return 0;
		}
		if (ChatShare.sending()) {
			source.sendError(Component.translatable("dioramaplus.share.busy"));
			return 0;
		}
		DrawingPack pack = ChatShare.latest(mc, count);
		if (pack == null) {
			source.sendError(Component.translatable("dioramaplus.drawings.not_ready"));
			return 0;
		}
		if (pack.drawings.isEmpty()) {
			source.sendError(Component.translatable("dioramaplus.drawings.none"));
			return 0;
		}
		int parts = dev.hiorcraft.dioramaplus.drawing.ChatParts.partsFor(pack.toChatPayload());
		if (parts > dev.hiorcraft.dioramaplus.drawing.ChatParts.MAX_PARTS) {
			source.sendError(Component.translatable("dioramaplus.share.too_big", pack.drawings.size(), parts, dev.hiorcraft.dioramaplus.drawing.ChatParts.MAX_PARTS));
			return 0;
		}
		int sent = ChatShare.send(player, pack);
		source.sendFeedback(Component.translatable("dioramaplus.share.sent", pack.drawings.size(), player, sent));
		return sent;
	}

	private static int acceptDrawings(FabricClientCommandSource source, String id) {
		DrawingShare.Imported imported = ChatShare.accept(Minecraft.getInstance(), id);
		if (imported == null) {
			source.sendError(Component.translatable("dioramaplus.share.gone"));
			return 0;
		}
		source.sendFeedback(Component.translatable("dioramaplus.drawings.imported", imported.added(), imported.alreadyThere()));
		Minecraft mc = Minecraft.getInstance();
		String here = mc.level == null ? "" : mc.level.dimension().identifier().toString();
		if (imported.added() > 0 && !imported.from().isEmpty() && !imported.from().equals(here)) {
			source.sendFeedback(Component.translatable("dioramaplus.drawings.other_dimension", imported.from()).withStyle(ChatFormatting.YELLOW));
		}
		return imported.added();
	}

	private static int importDrawings(FabricClientCommandSource source, String name) {
		Minecraft mc = Minecraft.getInstance();
		DrawingPack pack;
		try {
			pack = name == null ? DrawingPack.parse(mc.keyboardHandler.getClipboard()) : DrawingShare.readFile(name);
		} catch (java.io.IOException | RuntimeException e) {
			source.sendError(Component.translatable("dioramaplus.drawings.unreadable", String.valueOf(e.getMessage())));
			return 0;
		}
		DrawingShare.Imported imported = DrawingShare.add(mc, pack);
		if (imported == null) {
			source.sendError(Component.translatable("dioramaplus.drawings.not_ready"));
			return 0;
		}
		source.sendFeedback(Component.translatable("dioramaplus.drawings.imported", imported.added(), imported.alreadyThere()));
		String here = mc.level == null ? "" : mc.level.dimension().identifier().toString();
		if (imported.added() > 0 && !imported.from().isEmpty() && !imported.from().equals(here)) {
			source.sendFeedback(Component.translatable("dioramaplus.drawings.other_dimension", imported.from()).withStyle(ChatFormatting.YELLOW));
		}
		return imported.added();
	}

	private static int levelId(FabricClientCommandSource source, Boolean ignore) {
		String address = LevelIds.address();
		if (address == null) {
			source.sendError(Component.translatable("dioramaplus.levelid.no_server"));
			return 0;
		}
		if (ignore != null) {
			LevelIds.ignore(address, ignore);
			source.sendFeedback(Component.translatable(ignore ? "dioramaplus.levelid.now_ignored" : "dioramaplus.levelid.now_used", address));
			return 1;
		}
		boolean ignored = PlusConfig.get().ignoreLevelIds.contains(address);
		Integer last = LevelIds.lastSeen();
		source.sendFeedback(Component.translatable(ignored ? "dioramaplus.levelid.ignored" : "dioramaplus.levelid.used", address,
			last == null ? Component.translatable("dioramaplus.levelid.none") : Component.literal(Integer.toString(last))));
		source.sendFeedback(ignored
			? button("dioramaplus.levelid.use", "/dioramaplus levelid use", ChatFormatting.AQUA)
			: button("dioramaplus.levelid.ignore", "/dioramaplus levelid ignore", ChatFormatting.AQUA));
		return 1;
	}

	private static MutableComponent button(String key, String command, ChatFormatting color) {
		return Component.literal("[").append(Component.translatable(key)).append("]").withStyle(style -> style.withColor(color)
			.withClickEvent(new ClickEvent.RunCommand(command))
			.withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
	}
}
