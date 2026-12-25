package dev.hiorcraft.dioramaplus;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;

/** {@code config/dioramaplus.json}. Nur vom Client-Thread benutzt. */
public final class PlusConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static PlusConfig instance;

	/** Mit Xaero's Mods installiert: getrackte Spieler (Freunde, Clan) auch an Diorama geben. */
	public boolean trackedPlayersWithXaero = true;
	/** Beim Betreten einer Welt sagen, dass es Xaero-Karten zum Importieren gibt. */
	public boolean importHint = true;
	/** Wegpunkt-Labels in der Welt nur beim Anschauen, und was dann dasteht; OFF lässt Dioramas Einstellung gelten. */
	public LookLabels.Mode waypointLookLabel = LookLabels.Mode.OFF;
	/** Wie Wegpunkte gezeichnet werden: Dioramas Stecknadel ein farbiges Quadrat mit den Initialen oder das Banner, das Vanilla auf Karten zeigt. */
	public WaypointStyle waypointStyle = WaypointStyle.PIN;

	public enum WaypointStyle {
		PIN,
		SQUARE,
		BANNER
	}

	/** Der Rahmen um die Köpfe auf dem Radar; aus zeichnet sie ganz ohne. */
	public boolean radarOutline = true;
	/** Regen auf Dioramas Karte zeigen, solange es in der Welt regnet. */
	public boolean mapRain = true;
	/** Der Flüsterbefehl des Servers ohne Schrägstrich, mit dem Zeichnungen geteilt werden. */
	public String shareCommand = "msg";
	/** Serveradressen (klein geschrieben), deren Level-IDs ignoriert werden: eine Karte pro Adresse. */
	public Set<String> ignoreLevelIds = new LinkedHashSet<>();
	/** Laufende Importe: Diorama-Welt und Dimension auf den Xaero-Kartenordner. */
	public Map<String, String> imports = new LinkedHashMap<>();
	/** Welten und Dimensionen, für die der Hinweis schon kam. */
	public Set<String> hinted = new LinkedHashSet<>();

	public static PlusConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(DioramaPlus.MOD_ID + ".json");
	}

	private static PlusConfig load() {
		Path file = file();
		if (Files.isRegularFile(file)) {
			try {
				PlusConfig read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), PlusConfig.class);
				if (read != null) {
					if (read.ignoreLevelIds == null) {
						read.ignoreLevelIds = new LinkedHashSet<>();
					}
					if (read.imports == null) {
						read.imports = new LinkedHashMap<>();
					}
					if (read.hinted == null) {
						read.hinted = new LinkedHashSet<>();
					}
					return read;
				}
			} catch (IOException | RuntimeException e) {
				DioramaPlus.LOGGER.warn("{} ist nicht lesbar, es gelten die Standardwerte", file, e);
			}
		}
		return new PlusConfig();
	}

	public void save() {
		Path file = file();
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temp, GSON.toJson(this), StandardCharsets.UTF_8);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			DioramaPlus.LOGGER.warn("{} konnte nicht gespeichert werden", file, e);
		}
	}
}
