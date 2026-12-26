package dev.rool.client;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

/**
 * Fits a song file of the player to a dance. A dance knows the rhythm of its song (a "print": how hard each moment hits in a few bands of
 * pitch, nothing that could be listened to), and this finds that rhythm in the file: where it begins and how much faster or slower it is.
 */
final class Tune {
	/** A whole song in memory. */
	record Pcm(short[] data, int channels, int rate) {
		int frames() {
			return data.length / channels;
		}

		double seconds() {
			return frames() / (double) rate;
		}
	}

	/** Second `t` of the dance is second start + t * step of the file. `known`: it is the song the dance was made to. */
	record Fit(double start, double step, float gain, double score, boolean known) {}

	private static final int MAX_SECONDS = 12 * 60;
	private static final int BANDS = 6;
	private static final int[] EDGES = {40, 150, 400, 1000, 2500, 5500, 9500};
	private static final int PER_SECOND = 100;
	private static final int FFT = 512;
	private static final float QUANT = 20f;
	/** The song may begin this much before the file does. */
	private static final int LEAD = 3 * PER_SECOND;
	/** From this score on it is the song that was looked for. Another song gets some 0.2, a plain beat 0.45. */
	static final double SURE = 0.55;

	private Tune() {}

	/* ------------------------------------------------------------- opening a file */

	/** What kind of sound this is by its first bytes: ogg, wav, mp3, or null with anything else. */
	static String kind(byte[] b) {
		if (b.length < 64) {
			return null;
		}
		if (b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S') {
			return "ogg";
		}
		if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'A') {
			return "wav";
		}
		// a layer 3 frame; ADTS sound (.aac) begins alike but has 0 for the layer
		if (b[0] == 'I' && b[1] == 'D' && b[2] == '3' || (b[0] & 0xFF) == 0xFF && (b[1] & 0xE0) == 0xE0 && (b[1] & 6) == 2) {
			return "mp3";
		}
		return null;
	}

	static Pcm open(byte[] file) throws Exception {
		String kind = kind(file);
		if (kind == null) {
			throw new IOException("not an mp3, ogg or wav file");
		}
		Pcm out = kind.equals("ogg") ? Song.unpack(file, MAX_SECONDS) : kind.equals("wav") ? wav(file) : mp3(file);
		// silence at the end is not a part of the song
		int end = out.data().length;
		while (end > 0 && Math.abs(out.data()[end - 1]) < 100) {
			end--;
		}
		out = new Pcm(Arrays.copyOf(out.data(), Math.min(out.data().length, (end / out.channels() + 1) * out.channels())), out.channels(), out.rate());
		if (out.seconds() < 2) {
			throw new IOException("too short for a song");
		}
		return out;
	}

	private static Pcm wav(byte[] file) throws Exception {
		try (AudioInputStream raw = AudioSystem.getAudioInputStream(new ByteArrayInputStream(file))) {
			AudioFormat f = raw.getFormat();
			int channels = Math.min(2, f.getChannels());
			AudioFormat want = new AudioFormat(f.getSampleRate(), 16, channels, true, false);
			try (AudioInputStream in = AudioSystem.getAudioInputStream(want, raw)) {
				byte[] b = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 16L, (long) (MAX_SECONDS * f.getSampleRate()) * channels * 2));
				short[] out = new short[b.length / 2 / channels * channels];
				for (int i = 0; i < out.length; i++) {
					out[i] = (short) (b[i * 2] & 0xFF | b[i * 2 + 1] << 8);
				}
				return new Pcm(out, channels, (int) f.getSampleRate());
			}
		}
	}

	private static Pcm mp3(byte[] file) throws Exception {
		Bitstream stream = new Bitstream(new ByteArrayInputStream(file));
		Decoder decoder = new Decoder();
		short[] out = new short[1 << 20];
		int size = 0;
		int channels = 0;
		int rate = 0;
		try {
			while (rate == 0 || size < (long) MAX_SECONDS * rate * channels) {
				Header h;
				try {
					h = stream.readFrame();
				} catch (javazoom.jl.decoder.BitstreamException e) {
					break; // rubbish after the music
				}
				if (h == null) {
					break;
				}
				SampleBuffer got;
				try {
					got = (SampleBuffer) decoder.decodeFrame(h, stream);
				} catch (javazoom.jl.decoder.DecoderException | ArrayIndexOutOfBoundsException e) {
					stream.closeFrame();
					continue; // one broken frame is not worth the whole song
				}
				if (rate == 0) {
					rate = got.getSampleFrequency();
					channels = got.getChannelCount();
				}
				if (got.getSampleFrequency() == rate && got.getChannelCount() == channels) {
					int n = got.getBufferLength();
					if (size + n > out.length) {
						out = Arrays.copyOf(out, out.length * 2);
					}
					System.arraycopy(got.getBuffer(), 0, out, size, n);
					size += n;
				}
				stream.closeFrame();
			}
		} finally {
			stream.close();
		}
		if (rate == 0) {
			throw new IOException("no music in this mp3");
		}
		return new Pcm(Arrays.copyOf(out, size), channels, rate);
	}

	/* ------------------------------------------------------------- the rhythm */

	/** How hard each hundredth of a second hits in every band, evened out. */
	static float[][] rhythm(Pcm song) {
		int skip = Math.max(1, Math.round(song.rate() / 22050f));
		int n = song.frames() / skip;
		float rate = song.rate() / (float) skip;
		float[] x = new float[n];
		int ch = song.channels();
		for (int i = 0; i < n; i++) {
			int sum = 0;
			for (int j = i * skip * ch; j < (i + 1) * skip * ch; j++) {
				sum += song.data()[j];
			}
			x[i] = sum / (32768f * skip * ch);
		}
		int count = Math.max(1, (int) ((n - FFT) * (long) PER_SECOND / rate));
		float[][] loud = new float[BANDS][count];
		int[] to = new int[BANDS + 1];
		for (int b = 0; b <= BANDS; b++) {
			to[b] = Math.max(1, Math.min(FFT / 2, Math.round(EDGES[b] * FFT / rate)));
		}
		float[] window = new float[FFT];
		for (int i = 0; i < FFT; i++) {
			window[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / FFT));
		}
		Fourier f = new Fourier(FFT);
		float[] re = new float[FFT];
		float[] im = new float[FFT];
		for (int t = 0; t < count; t++) {
			int at = Math.round(t * rate / PER_SECOND);
			for (int i = 0; i < FFT; i++) {
				re[i] = at + i < n ? x[at + i] * window[i] : 0f;
				im[i] = 0f;
			}
			f.run(re, im, false);
			for (int b = 0; b < BANDS; b++) {
				float sum = 0;
				for (int i = to[b]; i < to[b + 1]; i++) {
					sum += re[i] * re[i] + im[i] * im[i];
				}
				loud[b][t] = (float) Math.sqrt(sum);
			}
		}
		for (float[] band : loud) {
			double mean = 1e-9;
			for (float v : band) {
				mean += v / count;
			}
			float last = 0;
			for (int t = 0; t < count; t++) {
				float now = (float) Math.log1p(8 * band[t] / mean);
				band[t] = t == 0 ? 0 : Math.max(0, now - last);
				last = now;
			}
			// less than usual counts too, or everything would look a little like everything
			double[] sums = new double[count + 1];
			for (int t = 0; t < count; t++) {
				sums[t + 1] = sums[t] + band[t];
			}
			double power = 1e-9;
			for (int t = 0; t < count; t++) {
				int a = Math.max(0, t - PER_SECOND / 2);
				int z = Math.min(count, t + PER_SECOND / 2);
				band[t] -= (float) ((sums[z] - sums[a]) / (z - a));
				power += band[t] * band[t] / count;
			}
			float scale = (float) (1 / Math.sqrt(power));
			for (int t = 0; t < count; t++) {
				band[t] = Math.max(-6f, Math.min(6f, band[t] * scale));
			}
		}
		return loud;
	}

	static String pack(float[][] rhythm, int seconds) {
		int n = Math.min(rhythm[0].length, seconds * PER_SECOND);
		byte[] out = new byte[n * BANDS];
		for (int t = 0; t < n; t++) {
			for (int b = 0; b < BANDS; b++) {
				out[t * BANDS + b] = (byte) Math.round(rhythm[b][t] * QUANT);
			}
		}
		return Base64.getEncoder().encodeToString(out);
	}

	static float[][] print(String packed) {
		byte[] in = Base64.getDecoder().decode(packed);
		float[][] out = new float[BANDS][in.length / BANDS];
		for (int i = 0; i < out[0].length * BANDS; i++) {
			out[i % BANDS][i / BANDS] = in[i] / QUANT;
		}
		return out;
	}

	/* ------------------------------------------------------------- finding one in the other */

	/**
	 * The best place of `print` in `song` with the song `step` times as fast: {score, frame it begins at}. Uses `use` frames of the print;
	 * of places that are `near` as good as the best the first one counts.
	 */
	private static double[] place(float[][] song, float[][] print, int use, double step, double near) {
		int n = song[0].length;
		int len = (int) (use * step);
		if (len < 3 * PER_SECOND || len * 3 / 4 >= n + LEAD) {
			return new double[] {0, 0};
		}
		int size = Integer.highestOneBit(n + LEAD + len) * 2;
		Fourier f = new Fourier(size);
		float[] sumRe = new float[size];
		float[] sumIm = new float[size];
		double own = 1e-9;
		double[] power = new double[n + LEAD + 1];
		for (int b = 0; b < BANDS; b++) {
			// two real rows in one transform: the song as its real part, the print as its imaginary one
			float[] re = new float[size];
			float[] im = new float[size];
			System.arraycopy(song[b], 0, re, LEAD, n);
			for (int t = 0; t < len; t++) {
				im[t] = at(print[b], t / step);
				own += im[t] * im[t];
			}
			for (int t = 0; t < n + LEAD; t++) {
				power[t + 1] += re[t] * re[t];
			}
			f.run(re, im, false);
			for (int i = 0; i < size; i++) {
				int j = size - i & size - 1;
				float ar = (re[i] + re[j]) / 2;
				float ai = (im[i] - im[j]) / 2;
				float br = (im[i] + im[j]) / 2;
				float bi = (re[j] - re[i]) / 2;
				sumRe[i] += ar * br + ai * bi;
				sumIm[i] += ai * br - ar * bi;
			}
		}
		for (int t = 0; t < n + LEAD; t++) {
			power[t + 1] += power[t];
		}
		f.run(sumRe, sumIm, true);
		double best = 0;
		int places = n + LEAD - len * 3 / 4; // the end of the song may cut it off
		for (int t = 0; t < places; t++) {
			sumRe[t] /= (float) Math.sqrt(own * Math.max(own * 0.2, power[Math.min(n + LEAD, t + len)] - power[t]));
			best = Math.max(best, sumRe[t]);
		}
		// a song that repeats itself fits in many places nearly as well: the first of them is meant
		for (int t = 0; t < places; t++) {
			if (sumRe[t] >= best * near) {
				int top = t;
				for (int i = t; i < Math.min(places, t + 8); i++) {
					top = sumRe[i] > sumRe[top] ? i : top;
				}
				return new double[] {sumRe[top], top - LEAD};
			}
		}
		return new double[] {0, 0};
	}

	private static float at(float[] a, double t) {
		int i = (int) Math.floor(t);
		if (i < 0 || i >= a.length - 1) {
			return i == a.length - 1 ? a[i] : 0f;
		}
		return a[i] + (a[i + 1] - a[i]) * (float) (t - i);
	}

	private static double score(float[][] song, float[][] print, int use, double step, double start) {
		double both = 0;
		double a = 1e-9;
		double c = 1e-9;
		for (int b = 0; b < BANDS; b++) {
			for (int t = 0; t < use; t++) {
				float s = at(song[b], start + t * step);
				float p = print[b][t];
				both += s * p;
				a += s * s;
				c += p * p;
			}
		}
		return both / Math.sqrt(a * c);
	}

	/** How sure it is that this is the song of the print, 0 to 1, with where and how fast: {score, start in frames, step}. */
	static double[] find(float[][] song, float[][] print) {
		int use = Math.min(print[0].length, (int) (song[0].length * 0.9));
		double[] first = place(song, print, use, 1, 0.9);
		double[] best = {first[0], first[1], 1};
		int piece = Math.min(use, 10 * PER_SECOND); // for a short piece a speed that is a little off does not matter yet
		if (best[0] < 0.6) {
			double top = 0;
			double[] rough = null;
			for (double step = 0.72; step < 1.4; step *= 1.004) {
				double[] p = place(song, print, piece, step, 0.9);
				if (p[0] > top) {
					top = p[0];
					rough = new double[] {p[0], p[1], step};
				}
			}
			if (rough != null && top > best[0]) {
				best = rough;
			}
		}
		if (best[0] < 0.2) {
			return best;
		}
		// closer and closer
		int upTo = best[2] == 1 ? use : piece;
		for (double[] r : new double[][] {{0.0036, 0.0009, 4, 1}, {0.0009, 0.0003, 2, 0.5}, {0.0003, 0.00005, 1, 0.25}, {0.00005, 0.00001, 0.3, 0.1}}) {
			double mid = best[2];
			double from = best[1];
			best[0] = 0;
			for (double step = mid - r[0]; step <= mid + r[0] + 1e-9; step += r[1]) {
				for (double s = from - r[2]; s <= from + r[2] + 1e-9; s += r[3]) {
					double v = score(song, print, upTo, step, s);
					if (v > best[0]) {
						best = new double[] {v, s, step};
					}
				}
			}
			upTo = use;
		}
		// now that the speed is known: is this really the first time the tune comes?
		double[] again = place(song, print, use, best[2], 0.96);
		if (Math.abs(again[1] - best[1]) > 3) {
			double step = best[2];
			double from = again[1];
			double[] other = {0, from, step};
			for (double s = from - 3; s <= from + 3; s += 0.1) {
				double v = score(song, print, use, step, s);
				if (v > other[0]) {
					other = new double[] {v, s, step};
				}
			}
			if (other[0] > best[0] * (other[1] < best[1] ? 0.96 : 1.05)) {
				best = other;
			}
		}
		return best;
	}

	/** The fit for the song that `find` found. */
	static Fit fit(Pcm song, double[] found) {
		return new Fit(found[1] / PER_SECOND, found[2], gain(song), found[0], true);
	}

	/** Fits some other song to a dance whose round is `round` seconds and `beats` beats long. */
	static Fit guess(Pcm song, float[][] rhythm, double round, double beats) {
		double[] own = beat(rhythm);
		double step = 1;
		if (own != null && beats > 0) {
			// the dance keeps its time, so the song is played a little faster or slower; twice or half as many beats fit as well
			double want = round / beats;
			double near = 9;
			for (double times : new double[] {0.5, 1, 2}) {
				double s = own[0] * times / want;
				if (Math.abs(Math.log(s)) < near) {
					near = Math.abs(Math.log(s));
					step = s;
				}
			}
			if (near > Math.log(1.22)) {
				step = 1;
			}
		}
		return new Fit(own == null ? 0 : own[1], step, gain(song), 0, false);
	}

	/** The beat of an unknown song: {seconds between two beats, second of the first one}, or null. */
	private static double[] beat(float[][] rhythm) {
		int n = Math.min(rhythm[0].length, 90 * PER_SECOND);
		if (n < 6 * PER_SECOND) {
			return null;
		}
		float[] all = new float[n];
		for (int b = 0; b < BANDS; b++) {
			for (int t = 0; t < n; t++) {
				all[t] += Math.max(0, rhythm[b][t]) * (b == 0 ? 2 : 1);
			}
		}
		double best = 0;
		double beat = 0;
		double phase = 0;
		for (double p = PER_SECOND * 60 / 180.0; p <= PER_SECOND * 60 / 70.0; p *= 1.0007) {
			for (double at = 0; at < p; at += 1) {
				double sum = 0;
				int k = 0;
				for (double t = at; t < n - 1; t += p, k++) {
					int i = (int) t;
					sum += Math.max(all[i], all[i + 1]);
				}
				if (sum / k > best) {
					best = sum / k;
					beat = p;
					phase = at;
				}
			}
		}
		// the first beat with music on it
		double mean = 0;
		for (float v : all) {
			mean += v / n;
		}
		while (phase + beat < n - 1 && Math.max(all[(int) phase], all[(int) phase + 1]) < mean) {
			phase += beat;
		}
		return new double[] {beat / PER_SECOND, phase / PER_SECOND};
	}

	/** Every song about as loud as the others. */
	private static float gain(Pcm song) {
		double power = 1e-9;
		int top = 1;
		for (short v : song.data()) {
			power += (double) v * v;
			top = Math.max(top, Math.abs((int) v));
		}
		return (float) Math.min(0.16 * 32768 / Math.sqrt(power / song.data().length), 0.97 * 32768 / top);
	}

	/** The fast Fourier transform for one size (a power of two). */
	private static final class Fourier {
		private final int n;
		private final float[] cos;
		private final float[] sin;

		Fourier(int n) {
			this.n = n;
			cos = new float[n / 2];
			sin = new float[n / 2];
			for (int i = 0; i < n / 2; i++) {
				cos[i] = (float) Math.cos(2 * Math.PI * i / n);
				sin[i] = (float) Math.sin(2 * Math.PI * i / n);
			}
		}

		void run(float[] re, float[] im, boolean back) {
			for (int i = 1, j = 0; i < n; i++) {
				int bit = n >> 1;
				for (; (j & bit) != 0; bit >>= 1) {
					j ^= bit;
				}
				j ^= bit;
				if (i < j) {
					float t = re[i];
					re[i] = re[j];
					re[j] = t;
					t = im[i];
					im[i] = im[j];
					im[j] = t;
				}
			}
			for (int len = 2; len <= n; len <<= 1) {
				int half = len / 2;
				int jump = n / len;
				for (int i = 0; i < n; i += len) {
					for (int k = 0; k < half; k++) {
						float wr = cos[k * jump];
						float wi = back ? sin[k * jump] : -sin[k * jump];
						int a = i + k;
						int b = a + half;
						float xr = re[b] * wr - im[b] * wi;
						float xi = re[b] * wi + im[b] * wr;
						re[b] = re[a] - xr;
						im[b] = im[a] - xi;
						re[a] += xr;
						im[a] += xi;
					}
				}
			}
			if (back) {
				for (int i = 0; i < n; i++) {
					re[i] /= n;
					im[i] /= n;
				}
			}
		}
	}
}
