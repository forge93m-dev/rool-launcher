package dev.rool.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.Identifier;

/**
 * Pictures of models, painted by ourselves on another thread. A menu full of real 3D models is slow, and some game versions
 * cannot draw them in a menu at all; a finished picture costs next to nothing.
 */
final class Painter {
	private static final int KEEP = 90;
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "roolclient-painter");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});
	private static final Map<String, Painting> READY = new LinkedHashMap<>(16, 0.75f, true);
	private static int counter;
	private static long begunAt;
	private static long movedAt;

	private Painter() {}

	/** From where it is seen: the height (0 the feet, 32 the top of the head) in the middle, half the height shown, the turn in radians. */
	record View(float middle, float half, float yaw) {}

	/** A model taken apart: 4 corners of x, y, z, u, v for every face, and the picture on it. */
	record Shape(float[] corners, int[] colors, int width, int height) {}

	private static final class Painting {
		CompletableFuture<int[]> work;
		Identifier texture;
		int w;
		int h;
	}

	/**
	 * The finished picture, or null while it is being painted. `shape` is asked for only when a new picture begins, and at
	 * most one begins every few milliseconds, so opening a page does not hold up the game.
	 */
	static Identifier still(String key, int w, int h, View view, java.util.function.Supplier<Shape> shape) {
		String full = key + "@" + w + "x" + h;
		Painting p = READY.get(full);
		if (p == null) {
			long now = System.nanoTime();
			if (now - begunAt < 12_000_000L || w < 2 || h < 2) {
				return null;
			}
			begunAt = now;
			Shape s = shape.get();
			if (s == null) {
				return null;
			}
			p = new Painting();
			p.w = w;
			p.h = h;
			p.work = CompletableFuture.supplyAsync(() -> paint(s, view, w, h, 2), WORKER);
			READY.put(full, p);
			if (READY.size() > KEEP) {
				Iterator<Painting> oldest = READY.values().iterator();
				Painting gone = oldest.next();
				oldest.remove();
				if (gone.texture != null) {
					Minecraft.getInstance().getTextureManager().release(gone.texture);
				}
			}
		}
		take(p);
		return p.texture;
	}

	/** The latest picture of something that moves: a new one is begun as soon as the last is done. */
	private static final Painting MOVING = new Painting();
	private static float movingShape = 1f;

	/** The width of the picture `moving` gave last, in heights. */
	static float movingShape() {
		return movingShape;
	}

	static Identifier moving(int w, int h, View view, java.util.function.Supplier<Shape> shape) {
		take(MOVING);
		long now = System.nanoTime();
		if (MOVING.work == null && now - movedAt > 24_000_000L && w > 1 && h > 1) {
			movedAt = now;
			Shape s = shape.get();
			if (s != null) {
				MOVING.w = w;
				MOVING.h = h;
				MOVING.work = CompletableFuture.supplyAsync(() -> paint(s, view, w, h, 1), WORKER);
			}
		}
		return MOVING.texture;
	}

	private static void take(Painting p) {
		if (p.work == null || !p.work.isDone()) {
			return;
		}
		int[] colors = null;
		try {
			colors = p.work.join();
		} catch (RuntimeException e) {
			RoolClient.LOGGER.warn("Could not paint a cosmetic: {}", e.toString());
		}
		p.work = null;
		if (colors != null) {
			if (p.texture != null) {
				Minecraft.getInstance().getTextureManager().release(p.texture);
			}
			p.texture = upload(colors, p.w, p.h);
			if (p == MOVING) {
				movingShape = p.w / (float) p.h;
			}
		}
	}

	static Identifier upload(int[] colors, int w, int h) {
		NativeImage image = new NativeImage(w, h, true);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				image.setPixel(x, y, colors[y * w + x]);
			}
		}
		Identifier id = Identifier.fromNamespaceAndPath("roolclient", "painted/" + counter++);
		Compat.texture(id, () -> "roolclient picture", image, false);
		return id;
	}

	/** The corners of everything that shows in this model, in the pose it has now. */
	static float[] corners(ModelPart root) {
		List<float[]> found = new ArrayList<>();
		// Stands in for the game's buffer: whatever the version, a corner arrives in the one call that takes eleven numbers.
		Object[] self = new Object[1];
		self[0] = java.lang.reflect.Proxy.newProxyInstance(Painter.class.getClassLoader(), new Class<?>[] {VertexConsumer.class}, (proxy, method, a) -> {
			if (a != null && a.length == 11) {
				found.add(new float[] {(Float) a[0] * 16f, (Float) a[1] * 16f, (Float) a[2] * 16f, (Float) a[4], (Float) a[5]});
			}
			return method.getReturnType().isInstance(proxy) ? proxy : null;
		});
		root.render(new PoseStack(), (VertexConsumer) self[0], 15728880, 0);
		float[] out = new float[found.size() * 5];
		for (int i = 0; i < found.size(); i++) {
			System.arraycopy(found.get(i), 0, out, i * 5, 5);
		}
		return out;
	}

	/** Paints it `fine` times larger both ways and shrinks that, for smooth edges. */
	private static int[] paint(Shape shape, View view, int w, int h, int fine) {
		int bw = w * fine;
		int bh = h * fine;
		float scale = bh / (2f * view.half);
		float cos = (float) Math.cos(view.yaw);
		float sin = (float) Math.sin(view.yaw);
		float tc = (float) Math.cos(0.13);
		float ts = (float) Math.sin(0.13);
		int[] big = new int[bw * bh];
		float[] depth = new float[bw * bh];
		java.util.Arrays.fill(depth, -1e9f);
		float[][] p = new float[4][5];
		float[] v = shape.corners;
		for (int i = 0; i + 20 <= v.length; i += 20) {
			for (int k = 0; k < 4; k++) {
				int n = i + k * 5;
				float y = 24f - v[n + 1] - view.middle;
				float x = v[n] * cos - v[n + 2] * sin;
				float z = -v[n + 2] * cos - v[n] * sin; // towards us
				p[k][0] = bw / 2f + x * scale;
				p[k][1] = bh / 2f - (y * tc - z * ts) * scale;
				p[k][2] = y * ts + z * tc;
				p[k][3] = v[n + 3] * shape.width;
				p[k][4] = v[n + 4] * shape.height;
			}
			// a face is flat and seen without perspective, so two edges tell where any point of it is
			float ax = p[1][0] - p[0][0];
			float ay = p[1][1] - p[0][1];
			float bx = p[3][0] - p[0][0];
			float by = p[3][1] - p[0][1];
			float det = ax * by - ay * bx;
			if (Math.abs(det) < 1e-3f) {
				continue;
			}
			// the same two lamps as in the launcher
			org.joml.Vector3f e1 = new org.joml.Vector3f(ax, -ay, (p[1][2] - p[0][2]) * scale);
			org.joml.Vector3f normal = e1.cross(new org.joml.Vector3f(bx, -by, (p[3][2] - p[0][2]) * scale)).normalize();
			if (normal.z < 0) {
				normal.negate();
			}
			float light = Math.min(1f, 0.5f + 0.42f * Math.max(0f, normal.dot(-0.313f, 0.671f, 0.671f)) + 0.3f * Math.max(0f, normal.dot(0.792f, 0.509f, 0.34f)));
			float minX = Math.min(Math.min(p[0][0], p[1][0]), Math.min(p[2][0], p[3][0]));
			float maxX = Math.max(Math.max(p[0][0], p[1][0]), Math.max(p[2][0], p[3][0]));
			float minY = Math.min(Math.min(p[0][1], p[1][1]), Math.min(p[2][1], p[3][1]));
			float maxY = Math.max(Math.max(p[0][1], p[1][1]), Math.max(p[2][1], p[3][1]));
			// the face's own part of the picture, so that no neighbour shows at its edge
			float u0 = Math.min(p[0][3], Math.min(p[1][3], p[3][3])) + 0.01f;
			float u1 = Math.max(p[0][3], Math.max(p[1][3], p[3][3])) - 0.01f;
			float v0 = Math.min(p[0][4], Math.min(p[1][4], p[3][4])) + 0.01f;
			float v1 = Math.max(p[0][4], Math.max(p[1][4], p[3][4])) - 0.01f;
			for (int py = Math.max(0, (int) minY); py <= Math.min(bh - 1, (int) maxY); py++) {
				for (int px = Math.max(0, (int) minX); px <= Math.min(bw - 1, (int) maxX); px++) {
					float x = px + 0.5f - p[0][0];
					float y = py + 0.5f - p[0][1];
					float s = (x * by - y * bx) / det;
					float t = (ax * y - ay * x) / det;
					if (s < 0 || t < 0 || s >= 1 || t >= 1) {
						continue;
					}
					float z = p[0][2] + (p[1][2] - p[0][2]) * s + (p[3][2] - p[0][2]) * t;
					int n = py * bw + px;
					if (z <= depth[n]) {
						continue;
					}
					float fu = Math.max(u0, Math.min(u1, p[0][3] + (p[1][3] - p[0][3]) * s + (p[3][3] - p[0][3]) * t));
					float fv = Math.max(v0, Math.min(v1, p[0][4] + (p[1][4] - p[0][4]) * s + (p[3][4] - p[0][4]) * t));
					int c = shape.colors[Math.max(0, Math.min(shape.height - 1, (int) fv)) * shape.width + Math.max(0, Math.min(shape.width - 1, (int) fu))];
					if (c >>> 24 < 100) {
						continue;
					}
					depth[n] = z;
					big[n] = 0xFF000000 | (int) ((c >> 16 & 255) * light) << 16 | (int) ((c >> 8 & 255) * light) << 8 | (int) ((c & 255) * light);
				}
			}
		}
		if (fine == 1) {
			return big;
		}
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int n = 0;
				int r = 0;
				int g = 0;
				int b = 0;
				for (int i = 0; i < fine * fine; i++) {
					int c = big[(y * fine + i / fine) * bw + x * fine + i % fine];
					if (c != 0) {
						n++;
						r += c >> 16 & 255;
						g += c >> 8 & 255;
						b += c & 255;
					}
				}
				if (n > 0) {
					out[y * w + x] = n * 255 / (fine * fine) << 24 | r / n << 16 | g / n << 8 | b / n;
				}
			}
		}
		return out;
	}
}
