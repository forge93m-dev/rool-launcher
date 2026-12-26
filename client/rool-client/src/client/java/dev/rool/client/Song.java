package dev.rool.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryUtil;

/**
 * A whole song under a dance, from the moment the dance is at, round and round until closed. It begins where the dance does (see
 * Tune.Fit), runs to its end, and what came before follows. One time through is a whole number of bars, with a little
 * silence where the end meets the beginning, so the two never part.
 */
final class Song implements AutoCloseable, Runnable {
	private static final int LATE = 150; // ms the sound may be off the dance before it jumps back to it
	private static final int TAPS = 16;
	private static final int PHASES = 512;
	private static final float[] SINC = sinc();

	private final Tune.Pcm song;
	private final Tune.Fit fit;
	private final long since;
	private final double bar;
	private volatile float volume;
	private volatile boolean closed;

	/** bar: seconds four beats of the dance take. */
	Song(Tune.Pcm song, Tune.Fit fit, double bar, long since, float volume) {
		this.song = song;
		this.fit = fit;
		this.bar = bar;
		this.since = since;
		this.volume = volume;
		Thread t = new Thread(this, "roolclient-song");
		t.setDaemon(true);
		t.start();
	}

	void volume(float v) {
		volume = v;
	}

	@Override
	public void close() {
		closed = true;
	}

	/** Unpacks an .ogg file. */
	static Tune.Pcm unpack(byte[] ogg, int seconds) throws IOException {
		ByteBuffer file = MemoryUtil.memAlloc(ogg.length);
		ShortBuffer part = null;
		long vorbis = 0;
		try {
			file.put(ogg).flip();
			IntBuffer error = MemoryUtil.memAllocInt(1);
			vorbis = STBVorbis.stb_vorbis_open_memory(file, error, null);
			MemoryUtil.memFree(error);
			if (vorbis == 0) {
				throw new IOException("not an ogg vorbis song");
			}
			int rate;
			int channels;
			try (STBVorbisInfo info = STBVorbisInfo.malloc()) {
				STBVorbis.stb_vorbis_get_info(vorbis, info);
				rate = info.sample_rate();
				channels = Math.min(2, info.channels());
			}
			long length = Integer.toUnsignedLong(STBVorbis.stb_vorbis_stream_length_in_samples(vorbis));
			short[] out = new short[(int) Math.min(length, (long) seconds * rate) * channels];
			part = MemoryUtil.memAllocShort(4096 * channels);
			int size = 0;
			while (size < out.length) {
				part.clear();
				int n = STBVorbis.stb_vorbis_get_samples_short_interleaved(vorbis, channels, part) * channels;
				if (n == 0) {
					break;
				}
				n = Math.min(n, out.length - size);
				part.get(0, out, size, n);
				size += n;
			}
			return new Tune.Pcm(size == out.length ? out : Arrays.copyOf(out, size), channels, rate);
		} finally {
			if (vorbis != 0) {
				STBVorbis.stb_vorbis_close(vorbis);
			}
			if (part != null) {
				MemoryUtil.memFree(part);
			}
			MemoryUtil.memFree(file);
		}
	}

	private static float[] sinc() {
		float[] out = new float[(PHASES + 1) * TAPS];
		for (int p = 0; p <= PHASES; p++) {
			double sum = 0;
			for (int i = 0; i < TAPS; i++) {
				double x = i - (TAPS / 2 - 1) - p / (double) PHASES;
				double w = 0.5 + 0.5 * Math.cos(Math.PI * Math.max(-1, Math.min(1, x / (TAPS / 2.0))));
				double v = Math.abs(x) < 1e-9 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x) * w;
				out[p * TAPS + i] = (float) v;
				sum += v;
			}
			for (int i = 0; i < TAPS; i++) {
				out[p * TAPS + i] /= (float) sum;
			}
		}
		return out;
	}

	/** Samples (of the output) in one time through the song. A tenth of a second too much is rather left out than waited out. */
	static long period(Tune.Pcm song, Tune.Fit fit, double bar) {
		return Math.round(Math.ceil((song.seconds() / fit.step() - 0.12) / bar) * bar * song.rate());
	}

	/** Writes `n` samples of the fitted song from output sample `from` on into `out` (interleaved, -32768 to 32767). */
	static void render(Tune.Pcm song, Tune.Fit fit, long period, long from, int n, float[] out) {
		int ch = song.channels();
		short[] d = song.data();
		int frames = song.frames();
		double begin = fit.start() * song.rate();
		double around = period * fit.step(); // the way round measured in the file
		for (int i = 0; i < n; i++) {
			double at = begin + Math.floorMod(from + i, period) * fit.step();
			at -= Math.floor(at / around) * around;
			int whole = (int) at;
			int row = (int) Math.round((at - whole) * PHASES) * TAPS;
			for (int c = 0; c < ch; c++) {
				float v = 0;
				int first = whole - (TAPS / 2 - 1);
				if (first >= 0 && first + TAPS <= frames) {
					for (int k = 0, j = first * ch + c; k < TAPS; k++, j += ch) {
						v += d[j] * SINC[row + k];
					}
				} else if (whole < frames) {
					for (int k = 0; k < TAPS; k++) {
						int j = first + k;
						v += j < 0 || j >= frames ? 0 : d[j * ch + c] * SINC[row + k];
					}
				}
				out[i * ch + c] = v * fit.gain();
			}
		}
	}

	/** Which sample of the output the dance is at right now. */
	private long due(int rate, long period) {
		return Math.floorMod((System.currentTimeMillis() - since) * rate / 1000, period);
	}

	@Override
	public void run() {
		int rate = song.rate();
		int channels = song.channels();
		int chunk = rate / 50; // 20 ms
		long period = period(song, fit, bar);
		float[] part = new float[chunk * channels];
		byte[] out = new byte[chunk * channels * 2];
		AudioFormat format = new AudioFormat(rate, 16, channels, true, false);
		try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
			line.open(format, rate / 8 * channels * 2);
			line.start();
			long from = due(rate, period);
			long base = line.getLongFramePosition();
			long at = from;
			float gain = 0f; // comes in and goes out softly, a hard edge would click
			boolean last = false;
			while (!last) {
				last = closed;
				render(song, fit, period, at, chunk, part);
				at += chunk;
				float want = last ? 0f : volume;
				for (int i = 0; i < part.length; i++) {
					float g = gain + (want - gain) * (i / channels + 1) / chunk;
					int v = Math.max(-32768, Math.min(32767, Math.round(part[i] * g)));
					out[i * 2] = (byte) v;
					out[i * 2 + 1] = (byte) (v >> 8);
				}
				gain = want;
				line.write(out, 0, out.length);
				// a computer that slept or stuttered: back to where the dance is
				long heard = Math.floorMod(from + line.getLongFramePosition() - base, period);
				long off = Math.floorMod(due(rate, period) - heard + period / 2, period) - period / 2;
				if (Math.abs(off) > (long) LATE * rate / 1000) {
					line.flush();
					from = due(rate, period);
					base = line.getLongFramePosition();
					at = from;
					gain = 0f;
				}
			}
			line.drain();
		} catch (Throwable e) {
			RoolClient.LOGGER.warn("Could not play the song of a dance: {}", e.toString());
		}
	}
}
