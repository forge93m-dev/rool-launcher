package dev.rool.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A picture or a looping animation (GIF) behind the title screen and the Rool menu. The player drops files into the
 * roolclient/backgrounds folder and picks one in the menu. Frames are shrunk once, in the background, to a size that
 * keeps memory small; the screen blur and tint that menus already have is drawn over it.
 */
public final class LiveBackground {
	private static final long BUDGET = 96L * 1024 * 1024; // bytes of frames kept in memory
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("roolclient", "bg/live");

	private static volatile Loaded loaded;
	private static String loading = "";
	private static int shownFrame = -1;
	private static Loaded shownFrom;
	private static long startedAt;
	private static boolean textureMade;

	private LiveBackground() {}

	private static final class Loaded {
		final String name;
		final int w;
		final int h;
		final int[][] frames;
		final int[] delays; // milliseconds
		final int total;

		Loaded(String name, int w, int h, int[][] frames, int[] delays) {
			this.name = name;
			this.w = w;
			this.h = h;
			this.frames = frames;
			this.delays = delays;
			int t = 0;
			for (int d : delays) {
				t += d;
			}
			this.total = Math.max(1, t);
		}
	}

	public static Path folder() {
		Path p = FabricLoader.getInstance().getGameDir().resolve("roolclient").resolve("backgrounds");
		try {
			Files.createDirectories(p);
		} catch (Exception ignored) {
		}
		return p;
	}

	/** File names the player can choose from. */
	public static List<String> names() {
		List<String> out = new ArrayList<>();
		try (Stream<Path> s = Files.list(folder())) {
			s.map(x -> x.getFileName().toString()).filter(n -> {
				String l = n.toLowerCase(Locale.ROOT);
				return l.endsWith(".gif") || l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || isVideo(n);
			}).sorted().forEach(out::add);
		} catch (Exception ignored) {
		}
		return out;
	}

	public static String selected() {
		String s = RoolClient.config.menuBackground;
		return s == null ? "" : s;
	}

	public static void select(String name) {
		RoolClient.config.menuBackground = name == null ? "" : name;
		RoolClient.config.save();
		loaded = null;
		loading = "";
	}

	public static void openFolder() {
		try {
			File dir = folder().toFile();
			String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
			if (os.contains("win")) {
				new ProcessBuilder("explorer", dir.getAbsolutePath()).start();
			} else if (os.contains("mac")) {
				new ProcessBuilder("open", dir.getAbsolutePath()).start();
			} else {
				new ProcessBuilder("xdg-open", dir.getAbsolutePath()).start();
			}
		} catch (Exception ignored) {
		}
	}

	/** Draws the chosen background over the whole screen. Returns false when none is chosen or it is still loading. */
	public static boolean draw(GuiGraphicsExtractor g, int width, int height) {
		if (selected().isEmpty()) {
			return false;
		}
		boolean shown = drawChosen(g, width, height);
		if (!shown) {
			// while it loads, a plain dark screen stands in for it, never the game's own panorama
			g.fill(0, 0, width, height, 0xFF0A0D12);
		}
		return shown;
	}

	/** Starts loading the chosen background without drawing it; true once its first picture is ready (or none is chosen). */
	public static boolean warm(int width, int height) {
		return selected().isEmpty() || drawChosen(null, width, height);
	}

	private static boolean drawChosen(GuiGraphicsExtractor g, int width, int height) {
		String want = selected();
		if (isVideo(want)) {
			return drawVideo(g, want, width, height);
		}
		Loaded l = loaded;
		if (l == null || !l.name.equals(want)) {
			if (!want.equals(loading)) {
				loading = want;
				Thread t = new Thread(() -> load(want), "rool-background");
				t.setDaemon(true);
				t.start();
			}
			return false;
		}
		if (shownFrom != l) {
			shownFrom = l;
			shownFrame = -1;
			startedAt = System.nanoTime();
		}
		long ms = (System.nanoTime() - startedAt) / 1_000_000L;
		int at = (int) (ms % l.total);
		int index = 0;
		while (index < l.delays.length - 1 && at >= l.delays[index]) {
			at -= l.delays[index];
			index++;
		}
		if (index != shownFrame) {
			shownFrame = index;
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, l.w, l.h, false);
			int[] px = l.frames[index];
			for (int y = 0; y < l.h; y++) {
				for (int x = 0; x < l.w; x++) {
					int c = px[y * l.w + x];
					image.setPixelABGR(x, y, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16));
				}
			}
			if (textureMade) {
				Minecraft.getInstance().getTextureManager().release(TEXTURE);
			}
			Compat.texture(TEXTURE, () -> "roolclient background", image, true);
			textureMade = true;
		}
		// the picture fills the screen, cropped at the sides it does not need
		double scale = Math.max(width / (double) l.w, height / (double) l.h);
		int rw = Math.min(l.w, (int) Math.ceil(width / scale));
		int rh = Math.min(l.h, (int) Math.ceil(height / scale));
		float fade = Math.min(1f, (System.nanoTime() - startedAt) / 500_000_000f);
		int alpha = Math.round(255 * fade);
		if (g != null) {
			Compat.blit(g, TEXTURE, 0, 0, (l.w - rw) / 2f, (l.h - rh) / 2f, width, height, rw, rh, l.w, l.h, (alpha << 24) | 0xFFFFFF);
		}
		return true;
	}

	/* ------------------------------------------------------------- video (through ffmpeg) */

	private static final int[] QUALITY_HEIGHT = {480, 720, 1080};
	private static final int[] QUALITY_FPS = {30, 30, 24};

	/** 0 is 480p, 1 is 720p, 2 is 1080p; the picture is kept this big and drawn full screen. */
	public static int quality() {
		Float v = RoolClient.config.numbers.get("bg.quality");
		return v == null ? 1 : Math.max(0, Math.min(2, Math.round(v)));
	}

	public static void setQuality(int q) {
		RoolClient.config.numbers.put("bg.quality", (float) q);
		RoolClient.config.save();
	}

	private record Frame(byte[] data, int w, int h) {}

	private static final AtomicReference<Frame> VIDEO_FRAME = new AtomicReference<>();
	private static int videoW = 1280;
	private static int videoH = 720;
	private static volatile long lastVideoDraw;
	private static volatile String videoWanted = "";
	private static Thread videoThread;
	private static volatile Boolean ffmpegFound;
	private static boolean videoTexture;
	private static long videoShownAt;

	static boolean isVideo(String name) {
		String l = name.toLowerCase(Locale.ROOT);
		return l.endsWith(".mp4") || l.endsWith(".webm") || l.endsWith(".mkv") || l.endsWith(".mov") || l.endsWith(".avi");
	}

	/** A file in the backgrounds folder, or a full path (used for Wallpaper Engine videos). */
	static File resolve(String name) {
		File f = new File(name);
		return f.isAbsolute() ? f : folder().resolve(name).toFile();
	}

	/** False when ffmpeg is known to be missing, so the menu can say so. */
	public static boolean ffmpegMissing() {
		return Boolean.FALSE.equals(ffmpegFound);
	}

	private static boolean checkFfmpeg() {
		if (ffmpegFound == null) {
			try {
				Process p = new ProcessBuilder("ffmpeg", "-version").redirectErrorStream(true).start();
				p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
				ffmpegFound = p.waitFor() == 0;
			} catch (Exception e) {
				ffmpegFound = false;
			}
		}
		return ffmpegFound;
	}

	private static boolean drawVideo(GuiGraphicsExtractor g, String want, int width, int height) {
		lastVideoDraw = System.nanoTime();
		int q = quality();
		String key = want + "@" + q;
		if (!key.equals(videoWanted) || videoThread == null || !videoThread.isAlive()) {
			videoWanted = key;
			VIDEO_FRAME.set(null);
			videoShownAt = videoTexture ? videoShownAt : 0; // a change of quality does not fade in again
			int h = QUALITY_HEIGHT[q];
			int w = h * 16 / 9;
			int fps = QUALITY_FPS[q];
			videoThread = new Thread(() -> playVideo(want, key, w, h, fps), "rool-background-video");
			videoThread.setDaemon(true);
			videoThread.start();
		}
		Frame fr = VIDEO_FRAME.getAndSet(null);
		if (fr != null) {
			byte[] frame = fr.data();
			videoW = fr.w();
			videoH = fr.h();
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, videoW, videoH, false);
			int i = 0;
			for (int y = 0; y < videoH; y++) {
				for (int x = 0; x < videoW; x++) {
					int r = frame[i] & 0xFF;
					int gr = frame[i + 1] & 0xFF;
					int b = frame[i + 2] & 0xFF;
					image.setPixelABGR(x, y, 0xFF000000 | (b << 16) | (gr << 8) | r);
					i += 4;
				}
			}
			if (videoTexture) {
				Minecraft.getInstance().getTextureManager().release(TEXTURE);
			}
			Compat.texture(TEXTURE, () -> "roolclient background", image, true);
			videoTexture = true;
			if (videoShownAt == 0) {
				videoShownAt = System.nanoTime();
			}
		}
		if (!videoTexture || videoShownAt == 0) {
			return false;
		}
		int vw = videoW;
		int vh = videoH;
		double scale = Math.max(width / (double) vw, height / (double) vh);
		int rw = Math.min(vw, (int) Math.ceil(width / scale));
		int rh = Math.min(vh, (int) Math.ceil(height / scale));
		int alpha = Math.round(255 * Math.min(1f, (System.nanoTime() - videoShownAt) / 500_000_000f));
		if (g != null) {
			Compat.blit(g, TEXTURE, 0, 0, (vw - rw) / 2f, (vh - rh) / 2f, width, height, rw, rh, vw, vh, (alpha << 24) | 0xFFFFFF);
		}
		return true;
	}

	/** Runs ffmpeg and keeps the newest picture; stops when the background has not been drawn for a while. */
	private static void playVideo(String name, String key, int vw, int vh, int fps) {
		if (!checkFfmpeg()) {
			RoolClient.LOGGER.warn("ffmpeg was not found, so the video background {} can not play", name);
			return;
		}
		File file = resolve(name);
		if (!file.isFile()) {
			return;
		}
		byte[] buffer = new byte[vw * vh * 4];
		while (key.equals(videoWanted)) {
			if (System.nanoTime() - lastVideoDraw > 2_000_000_000L) {
				return; // nobody is looking; the next draw starts it again
			}
			Process p = null;
			try {
				p = new ProcessBuilder("ffmpeg", "-hide_banner", "-loglevel", "quiet", "-re", "-stream_loop", "-1", "-i", file.getAbsolutePath(),
					"-an", "-sn", "-vf", "fps=" + fps + ",scale=" + vw + ":" + vh + ":flags=bicubic:force_original_aspect_ratio=increase,crop=" + vw + ":" + vh,
					"-pix_fmt", "rgba", "-f", "rawvideo", "-").redirectError(ProcessBuilder.Redirect.DISCARD).start();
				java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(p.getInputStream(), 1 << 20));
				while (key.equals(videoWanted)) {
					in.readFully(buffer);
					if (System.nanoTime() - lastVideoDraw > 2_000_000_000L) {
						return;
					}
					VIDEO_FRAME.set(new Frame(buffer.clone(), vw, vh));
				}
			} catch (Exception e) {
				// the video ended or ffmpeg stopped: start it again, unless it failed straight away
				try {
					Thread.sleep(500);
				} catch (InterruptedException ignored) {
					return;
				}
			} finally {
				if (p != null) {
					p.destroyForcibly();
				}
			}
		}
	}

	/** Video wallpapers from Wallpaper Engine's Steam Workshop folders. */
	public record Wallpaper(String title, String path) {}

	private static volatile List<Wallpaper> wallpapers;
	private static boolean scanning;

	/** The Wallpaper Engine videos found so far (empty until the first scan finishes). */
	public static List<Wallpaper> wallpaperEngine() {
		if (wallpapers == null && !scanning) {
			scanning = true;
			Thread t = new Thread(() -> wallpapers = scanWallpaperEngine(), "rool-wallpaper-scan");
			t.setDaemon(true);
			t.start();
		}
		return wallpapers == null ? List.of() : wallpapers;
	}

	private static List<Wallpaper> scanWallpaperEngine() {
		List<Wallpaper> out = new ArrayList<>();
		try {
			List<Path> libraries = new ArrayList<>();
			Path steam = Path.of("C:/Program Files (x86)/Steam");
			try {
				Process p = new ProcessBuilder("reg", "query", "HKCU\\Software\\Valve\\Steam", "/v", "SteamPath").redirectErrorStream(true).start();
				String text = new String(p.getInputStream().readAllBytes());
				p.waitFor();
				for (String line : text.split("\\R")) {
					if (line.contains("SteamPath")) {
						String v = line.substring(line.indexOf("REG_SZ") + 6).trim();
						if (!v.isEmpty()) {
							steam = Path.of(v);
						}
					}
				}
			} catch (Exception ignored) {
			}
			libraries.add(steam);
			Path vdf = steam.resolve("steamapps").resolve("libraryfolders.vdf");
			if (Files.exists(vdf)) {
				for (String line : Files.readAllLines(vdf)) {
					String t = line.trim();
					if (t.startsWith("\"path\"")) {
						String[] parts = t.split("\"");
						if (parts.length >= 4) {
							libraries.add(Path.of(parts[3].replace("\\\\", "/")));
						}
					}
				}
			}
			// Steam writes its own folder twice, spelled differently ("d:/games/steam" and "D:\\Games\\Steam"), so each
			// wallpaper is taken only once, by its Workshop number
			java.util.Set<String> seen = new java.util.HashSet<>();
			for (Path lib : libraries) {
				Path content = lib.resolve("steamapps").resolve("workshop").resolve("content").resolve("431960");
				if (!Files.isDirectory(content)) {
					continue;
				}
				try (Stream<Path> dirs = Files.list(content)) {
					for (Path dir : (Iterable<Path>) dirs::iterator) {
						Path project = dir.resolve("project.json");
						if (!Files.exists(project) || !seen.add(dir.getFileName().toString())) {
							continue;
						}
						com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(Files.readString(project)).getAsJsonObject();
						String type = o.has("type") ? o.get("type").getAsString() : "";
						String fileName = o.has("file") ? o.get("file").getAsString() : "";
						if (!type.equalsIgnoreCase("video") || fileName.isEmpty() || !Files.exists(dir.resolve(fileName))) {
							continue;
						}
						String title = o.has("title") ? o.get("title").getAsString() : dir.getFileName().toString();
						out.add(new Wallpaper(title, dir.resolve(fileName).toAbsolutePath().toString()));
					}
				}
			}
		} catch (Throwable t) {
			RoolClient.LOGGER.warn("Could not look for Wallpaper Engine videos", t);
		}
		out.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
		return out;
	}

	/** Picks the size frames are kept at, and how many frames to skip, so everything fits in the memory budget. */
	private static int[] plan(int srcW, int srcH, int n) {
		int w = Math.min(srcW, 640);
		int h = Math.max(1, Math.round(srcH * (w / (float) srcW)));
		while (n > 1 && (long) w * h * 4 * n > BUDGET && w > 320) {
			w = Math.max(320, w * 3 / 4);
			h = Math.max(1, Math.round(srcH * (w / (float) srcW)));
		}
		int keep = 1;
		while (n > 1 && (long) w * h * 4 * ((n + keep - 1) / keep) > BUDGET) {
			keep++;
		}
		return new int[] {w, h, keep};
	}

	private static int[] shrink(BufferedImage src, int w, int h) {
		BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = small.createGraphics();
		g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g2.drawImage(src, 0, 0, w, h, null);
		g2.dispose();
		return small.getRGB(0, 0, w, h, null, 0, w);
	}

	private static void load(String name) {
		try {
			File file = resolve(name);
			if (!file.isFile()) {
				return;
			}
			List<int[]> frames = new ArrayList<>();
			List<Integer> delays = new ArrayList<>();
			int[] size;
			if (!name.toLowerCase(Locale.ROOT).endsWith(".gif")) {
				BufferedImage one = ImageIO.read(file);
				if (one == null) {
					return;
				}
				size = plan(one.getWidth(), one.getHeight(), 1);
				frames.add(shrink(one, size[0], size[1]));
				delays.add(1000);
			} else {
				size = readGif(file, frames, delays);
			}
			if (frames.isEmpty()) {
				return;
			}
			int[] d = new int[delays.size()];
			for (int i = 0; i < d.length; i++) {
				d[i] = delays.get(i);
			}
			loaded = new Loaded(name, size[0], size[1], frames.toArray(new int[0][]), d);
		} catch (Throwable t) {
			RoolClient.LOGGER.warn("Could not load background {}", name, t);
		}
	}

	/** Reads every frame of a GIF put together as a viewer would see it, shrinking each as it goes. Returns the size kept. */
	private static int[] readGif(File file, List<int[]> frames, List<Integer> delays) throws Exception {
		ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
		try (var in = ImageIO.createImageInputStream(file)) {
			reader.setInput(in, false);
			int count = reader.getNumImages(true);
			int cw = 0;
			int ch = 0;
			try {
				IIOMetadataNode stream = (IIOMetadataNode) reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0");
				IIOMetadataNode lsd = (IIOMetadataNode) stream.getElementsByTagName("LogicalScreenDescriptor").item(0);
				cw = Integer.parseInt(lsd.getAttribute("logicalScreenWidth"));
				ch = Integer.parseInt(lsd.getAttribute("logicalScreenHeight"));
			} catch (Exception ignored) {
			}
			if (cw <= 0 || ch <= 0) {
				BufferedImage first = reader.read(0);
				cw = first.getWidth();
				ch = first.getHeight();
			}
			int[] size = plan(cw, ch, count);
			BufferedImage canvas = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
			BufferedImage before = null;
			String lastDisposal = "none";
			int lastX = 0;
			int lastY = 0;
			int lastW = 0;
			int lastH = 0;
			int carry = 0;
			for (int i = 0; i < count; i++) {
				BufferedImage frame = reader.read(i);
				IIOMetadataNode root = (IIOMetadataNode) reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
				IIOMetadataNode desc = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
				int fx = Integer.parseInt(desc.getAttribute("imageLeftPosition"));
				int fy = Integer.parseInt(desc.getAttribute("imageTopPosition"));
				String disposal = "none";
				int delay = 10;
				var gce = root.getElementsByTagName("GraphicControlExtension");
				if (gce.getLength() > 0) {
					IIOMetadataNode e = (IIOMetadataNode) gce.item(0);
					disposal = e.getAttribute("disposalMethod");
					delay = Integer.parseInt(e.getAttribute("delayTime"));
				}
				// undo what the previous frame asked to be undone before this one is drawn
				Graphics2D g2 = canvas.createGraphics();
				if (lastDisposal.equals("restoreToBackgroundColor")) {
					g2.setComposite(AlphaComposite.Clear);
					g2.fillRect(lastX, lastY, lastW, lastH);
					g2.setComposite(AlphaComposite.SrcOver);
				} else if (lastDisposal.equals("restoreToPrevious") && before != null) {
					g2.setComposite(AlphaComposite.Src);
					g2.drawImage(before, 0, 0, null);
					g2.setComposite(AlphaComposite.SrcOver);
				}
				if (disposal.equals("restoreToPrevious")) {
					before = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
					Graphics2D b = before.createGraphics();
					b.drawImage(canvas, 0, 0, null);
					b.dispose();
				}
				g2.drawImage(frame, fx, fy, null);
				g2.dispose();
				carry += Math.max(20, delay * 10);
				if (i % size[2] == 0 || i == count - 1) {
					frames.add(shrink(canvas, size[0], size[1]));
					delays.add(carry);
					carry = 0;
				}
				lastDisposal = disposal;
				lastX = fx;
				lastY = fy;
				lastW = frame.getWidth();
				lastH = frame.getHeight();
			}
			return size;
		} finally {
			reader.dispose();
		}
	}
}
