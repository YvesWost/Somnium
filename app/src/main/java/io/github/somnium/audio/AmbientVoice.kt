package io.github.somnium.audio

import io.github.somnium.data.AmbientSound
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural ambient layers, one stereo frame at a time, summed into the mix
 * bus so warmth, swell and limiter treat them like every other layer.
 *
 * The catalogue mirrors whisper-noise's recordings as synthesis: birds,
 * crickets, fan, thunder, storm, train, traffic, cafe murmur, library hush,
 * countryside, rainforest, winter wind and a dark drone, beside the original
 * rain / ocean / wind / fire / stream. Nothing is sampled, so the APK stays
 * small and no licence clearance is needed.
 *
 * Every primitive is computed once per frame and cached, then the active
 * layers sum scaled copies - composite scenes (countryside = birds + crickets
 * + wind) therefore share one bird population instead of advancing it twice.
 *
 * Timbre contract: no two water/wind layers may share a spectral shape. Ocean
 * is a low roar with a breaker cycle, stream is bright babble, wind moans in
 * the low mids, winter wind whistles in the highs. Sharing only an LFO rate
 * difference is not a difference the ear can hear.
 */
class AmbientVoice(private val sampleRate: Int, seed: Long = 0xA3B1) {

    private val rng = Random(seed)
    private val volumes = FloatArray(AmbientSound.entries.size)
    private var tick = 0L

    private val rainLp = FloatArray(2)
    private val rainDropEnv = FloatArray(2)
    private val fireLp = FloatArray(2)
    private val fireCrackle = FloatArray(2)
    private val pink = FloatArray(7)
    private var brown = 0f

    // ocean: cascaded low roar, surf band, foam high-pass
    private val oceanLpA = FloatArray(2)
    private val oceanLpB = FloatArray(2)
    private val oceanFoamLp = FloatArray(2)
    // stream: high-passed babble plus a little mid body, droplet plinks
    private val streamHpLp = FloatArray(2)
    private val streamMidLp = FloatArray(2)
    private val streamLowLp = FloatArray(2)
    private val plinkT = FloatArray(2)
    private val plinkLen = FloatArray(2)
    private val plinkF0 = FloatArray(2)
    private val plinkPhase = DoubleArray(2)
    // wind: low-mid body and moan band
    private val windLp = FloatArray(2)
    private val windHowlA = FloatArray(2)
    private val windHowlB = FloatArray(2)
    // winter: high hiss and sharp whistle band
    private val winterHpLp = FloatArray(2)
    private val winterHowlA = FloatArray(2)
    private val winterHowlB = FloatArray(2)

    private val birdT = FloatArray(2)
    private val birdLen = FloatArray(2)
    private val birdF0 = FloatArray(2)
    private val birdF1 = FloatArray(2)
    private val birdPhase = DoubleArray(2)
    private val cricketPhase = DoubleArray(2)
    private val fanLp = FloatArray(2)
    private val thunderLp = FloatArray(2)
    private val thunderEnv = FloatArray(2)
    private val stormLp = FloatArray(2)
    private val trainClick = FloatArray(2)
    private val trainLp = FloatArray(2)
    private val trafficLp = FloatArray(2)
    private val cafeLp = Array(3) { FloatArray(2) }
    private val cafeEnv = Array(3) { FloatArray(2) }
    private val cafeTarget = Array(3) { FloatArray(2) }
    private val cafeClink = FloatArray(2)
    private val pageEnv = FloatArray(2)
    private val creakT = FloatArray(2)
    private val creakLen = FloatArray(2)
    private val creakPhase = DoubleArray(2)

    // Cached primitive frames for this sample.
    private val fRain = FloatArray(2)
    private val fOcean = FloatArray(2)
    private val fWind = FloatArray(2)
    private val fFire = FloatArray(2)
    private val fStream = FloatArray(2)
    private val fBirds = FloatArray(2)
    private val fCrickets = FloatArray(2)
    private val fFan = FloatArray(2)
    private val fThunder = FloatArray(2)
    private val fStorm = FloatArray(2)
    private val fTrain = FloatArray(2)
    private val fTraffic = FloatArray(2)
    private val fCafe = FloatArray(2)
    private val fLibrary = FloatArray(2)
    private val fWinter = FloatArray(2)
    private val fDrone = FloatArray(2)

    /**
     * When true, the random one-off events (rain drops, fire crackle, thunder,
     * cup clinks, page turns, droplet plinks) are suppressed. Irregular
     * acoustic change is what disrupts serial recall; a concentration scene
     * should not contain it.
     */
    @Volatile var suppressTransients: Boolean = false

    fun setVolume(sound: AmbientSound, v: Float) {
        volumes[sound.ordinal] = v.coerceIn(0f, 1f)
    }

    fun getVolume(sound: AmbientSound): Float = volumes[sound.ordinal]

    fun setAll(values: Map<AmbientSound, Float>) {
        AmbientSound.entries.forEach { setVolume(it, values[it] ?: 0f) }
    }

    fun hasActiveLayer(): Boolean = volumes.any { it > 0.001f }

    private fun t(): Double = tick.toDouble() / sampleRate

    private fun wave(hz: Double): Float = sin(2.0 * PI * hz).toFloat()

    /** Sum of every active ambient layer into [out]. */
    fun next(out: FloatArray) {
        out[0] = 0f
        out[1] = 0f
        if (!hasActiveLayer()) { tick++; return }
        val allowEvents = !suppressTransients
        val time = t()

        for (ch in 0..1) {
            val white = rng.nextFloat() * 2f - 1f

            // rain: steady mid hiss with sparse drop ticks
            rainLp[ch] += 0.22f * (white - rainLp[ch])
            if (allowEvents && rng.nextFloat() < 0.00015f) rainDropEnv[ch] = 0.5f + rng.nextFloat() * 0.5f
            rainDropEnv[ch] *= 0.9992f
            fRain[ch] = rainLp[ch] * 1.8f + rainDropEnv[ch] * white * 0.6f

            // ocean: deep roar + surf band under an asymmetric breaker cycle,
            // foam hiss only at the crest. ~11 s period, channels offset.
            oceanLpA[ch] += 0.03f * (white - oceanLpA[ch])
            oceanLpB[ch] += 0.03f * (oceanLpA[ch] - oceanLpB[ch])
            oceanFoamLp[ch] += 0.5f * (white - oceanFoamLp[ch])
            val foam = white - oceanFoamLp[ch]
            val bp = ((time / 11.0) + ch * 0.13) % 1.0
            val breaker = (if (bp < 0.25) (bp / 0.25) * (bp / 0.25) else exp(-(bp - 0.25) * 3.5)).toFloat()
            fOcean[ch] = oceanLpB[ch] * 2.6f +
                (oceanLpA[ch] - oceanLpB[ch]) * 1.6f * breaker +
                foam * 0.55f * breaker * breaker * breaker

            // stream: bright babble, fast gurgle AM, droplet plinks
            streamHpLp[ch] += 0.35f * (white - streamHpLp[ch])
            streamMidLp[ch] += 0.2f * (white - streamMidLp[ch])
            streamLowLp[ch] += 0.05f * (white - streamLowLp[ch])
            val babble = (0.5f + 0.5f * wave(3.1 * time + ch * 1.1)) *
                (0.5f + 0.5f * wave(4.7 * time + ch * 2.3)) *
                (0.6f + 0.4f * wave(6.3 * time))
            if (plinkT[ch] <= 0f && allowEvents && rng.nextFloat() < 0.00012f) {
                plinkLen[ch] = 0.035f * sampleRate
                plinkT[ch] = plinkLen[ch]
                plinkF0[ch] = 1200f + rng.nextFloat() * 1400f
                plinkPhase[ch] = 0.0
            }
            var plink = 0f
            if (plinkT[ch] > 0f) {
                val prog = 1f - plinkT[ch] / plinkLen[ch]
                val hz = plinkF0[ch] * (1f - 0.45f * prog)
                plinkPhase[ch] = wrapPhase(plinkPhase[ch] + hz / sampleRate)
                val env = sin(PI * prog).toFloat()
                plink = wave(plinkPhase[ch]) * env * env * 0.22f
                plinkT[ch] -= 1f
            }
            fStream[ch] = (white - streamHpLp[ch]) * (0.35f + 0.85f * babble) * 1.2f +
                (streamMidLp[ch] - streamLowLp[ch]) * 0.35f + plink

            // wind: low-mid body plus a 400-700 Hz moan, slow irregular gusts
            windLp[ch] += 0.08f * (white - windLp[ch])
            windHowlA[ch] += 0.12f * (white - windHowlA[ch])
            windHowlB[ch] += 0.05f * (white - windHowlB[ch])
            val gust = 0.35f + 0.65f * (0.5f + 0.5f * wave(0.05 * time + ch * 0.9)) *
                (0.6f + 0.4f * wave(0.023 * time))
            val moan = 0.5f + 0.5f * wave(0.13 * time + ch * 1.9)
            fWind[ch] = windLp[ch] * 2.2f * gust + (windHowlA[ch] - windHowlB[ch]) * 1.4f * moan * gust

            // winter wind: cold high hiss plus a 1.2-2.2 kHz whistle, faster gusts
            winterHpLp[ch] += 0.12f * (white - winterHpLp[ch])
            winterHowlA[ch] += 0.3f * (white - winterHowlA[ch])
            winterHowlB[ch] += 0.16f * (white - winterHowlB[ch])
            val gustW = 0.3f + 0.7f * (0.5f + 0.5f * wave(0.11 * time + ch * 1.3)) *
                (0.6f + 0.4f * wave(0.047 * time))
            val whistle = 0.4f + 0.6f * (0.5f + 0.5f * wave(0.17 * time + ch * 2.1))
            fWinter[ch] = (white - winterHpLp[ch]) * 1.1f * gustW +
                (winterHowlA[ch] - winterHowlB[ch]) * 1.8f * whistle * gustW

            // fire
            fireLp[ch] += 0.04f * (white - fireLp[ch])
            if (allowEvents && rng.nextFloat() < 0.00008f) fireCrackle[ch] = 0.6f + rng.nextFloat() * 0.4f
            fireCrackle[ch] *= 0.995f
            fFire[ch] = fireLp[ch] * 3.0f + fireCrackle[ch] * white * 0.5f

            // birds: a chirp is a short sine glissando under a sin^2 window
            if (birdT[ch] <= 0f && allowEvents && rng.nextFloat() < 0.00002f) {
                birdLen[ch] = (0.12f + rng.nextFloat() * 0.18f) * sampleRate
                birdT[ch] = birdLen[ch]
                birdF0[ch] = 2200f + rng.nextFloat() * 1800f
                birdF1[ch] = birdF0[ch] + (rng.nextFloat() - 0.5f) * 1600f
                birdPhase[ch] = 0.0
            }
            fBirds[ch] = 0f
            if (birdT[ch] > 0f) {
                val prog = 1f - birdT[ch] / birdLen[ch]
                val hz = birdF0[ch] + (birdF1[ch] - birdF0[ch]) * prog
                birdPhase[ch] = wrapPhase(birdPhase[ch] + hz / sampleRate)
                val env = sin(PI * prog).toFloat()
                fBirds[ch] = wave(birdPhase[ch]) * env * env * 0.25f
                birdT[ch] -= 1f
            }

            // crickets: 4.3 kHz trill gated into chirp bursts
            cricketPhase[ch] = wrapPhase(cricketPhase[ch] + (4300f + ch * 37f) / sampleRate)
            val chirp = 0.5f + 0.5f * wave(1.4 * time + ch * 0.3)
            val trill = 0.5f + 0.5f * wave(25.0 * time)
            fCrickets[ch] = wave(cricketPhase[ch]) * chirp * chirp * chirp * trill * trill * 0.12f

            // fan: low whoosh plus a mains hum and blade sweep
            fanLp[ch] += 0.06f * (white - fanLp[ch])
            val whoosh = 0.7f + 0.3f * (0.5f + 0.5f * wave(11.0 * time))
            fFan[ch] = (fanLp[ch] * 1.7f + wave(120.0 * time) * 0.04f) * whoosh

            // thunder: sparse rumble with a long decay
            thunderLp[ch] += 0.012f * (white - thunderLp[ch])
            if (allowEvents && rng.nextFloat() < 0.000002f) thunderEnv[ch] = 0.7f + rng.nextFloat() * 0.3f
            thunderEnv[ch] *= 0.9995f
            fThunder[ch] = thunderLp[ch] * thunderEnv[ch] * 3.2f

            // storm: heavier rain under gusts, with its own distant rumble
            stormLp[ch] += 0.3f * (white - stormLp[ch])
            val gustS = 0.5f + 0.5f * wave(0.09 * time + ch * 1.7)
            fStorm[ch] = stormLp[ch] * 2.0f * gustS + fThunder[ch] * 0.7f

            // train: periodic double clack over a low rumble (constant, not random)
            val frac = (time * 1.6) % 1.0
            if (frac < 0.02 || (frac > 0.12 && frac < 0.14)) trainClick[ch] = 1f
            trainClick[ch] *= 0.98f
            trainLp[ch] += 0.03f * (white - trainLp[ch])
            fTrain[ch] = trainClick[ch] * white * 0.5f + trainLp[ch] * 1.1f

            // traffic: tyre rumble with slow pass-by swells
            trafficLp[ch] += 0.02f * (white - trafficLp[ch])
            val pass = 0.4f + 0.6f * (0.5f + 0.5f * wave(0.06 * time + ch * 1.7))
            fTraffic[ch] = trafficLp[ch] * 1.4f + nextPink() * pass * 0.8f

            // cafe: three formant bands under independent syllable envelopes
            var murmur = 0f
            for (b in 0..2) {
                val coef = when (b) { 0 -> 0.12f; 1 -> 0.25f; else -> 0.4f }
                cafeLp[b][ch] += coef * (white - cafeLp[b][ch])
                if (rng.nextFloat() < 0.0004f) cafeTarget[b][ch] = rng.nextFloat()
                cafeEnv[b][ch] += 0.002f * (cafeTarget[b][ch] - cafeEnv[b][ch])
                val band = if (b == 0) cafeLp[0][ch] else cafeLp[b][ch] - cafeLp[b - 1][ch]
                murmur += band * cafeEnv[b][ch]
            }
            if (allowEvents && rng.nextFloat() < 0.00002f) cafeClink[ch] = 1f
            cafeClink[ch] *= 0.995f
            fCafe[ch] = murmur * 0.5f + cafeClink[ch] * white * 0.3f

            // library: room hush, faint murmur, sparse page turns
            if (allowEvents && rng.nextFloat() < 0.00001f) pageEnv[ch] = 1f
            pageEnv[ch] *= 0.998f
            fLibrary[ch] = brown * 0.35f + murmur * 0.12f + pageEnv[ch] * white * 0.25f

            // dark drone: detuned lows under a slow creak
            if (creakT[ch] <= 0f && allowEvents && rng.nextFloat() < 0.000005f) {
                creakLen[ch] = 0.8f * sampleRate
                creakT[ch] = creakLen[ch]
                creakPhase[ch] = 0.0
            }
            var creak = 0f
            if (creakT[ch] > 0f) {
                val prog = 1f - creakT[ch] / creakLen[ch]
                creakPhase[ch] = wrapPhase(creakPhase[ch] + (300f - 120f * prog) / sampleRate)
                val env = sin(PI * prog).toFloat()
                creak = wave(creakPhase[ch]) * env * env * 0.1f
                creakT[ch] -= 1f
            }
            fDrone[ch] = (wave(55.0 * time) + wave(55.7 * time) + wave(82.4 * time)) * 0.06f +
                thunderLp[ch] * 0.8f + creak
        }

        brown = (brown + 0.02f * (rng.nextFloat() * 2f - 1f)).coerceIn(-1f, 1f)

        fun add(sound: AmbientSound, frame: FloatArray, scale: Float = 1f) {
            val v = volumes[sound.ordinal]
            if (v > 0.001f) {
                out[0] += frame[0] * v * scale
                out[1] += frame[1] * v * scale
            }
        }
        add(AmbientSound.RAIN, fRain)
        add(AmbientSound.OCEAN, fOcean)
        add(AmbientSound.WIND, fWind)
        add(AmbientSound.FIRE, fFire)
        add(AmbientSound.STREAM, fStream)
        add(AmbientSound.BIRDS, fBirds)
        add(AmbientSound.CRICKETS, fCrickets)
        add(AmbientSound.FAN, fFan)
        add(AmbientSound.THUNDER, fThunder)
        add(AmbientSound.STORM, fStorm)
        add(AmbientSound.TRAIN, fTrain)
        add(AmbientSound.TRAFFIC, fTraffic)
        add(AmbientSound.CAFE, fCafe)
        add(AmbientSound.LIBRARY, fLibrary)
        add(AmbientSound.WINTER_WIND, fWinter)
        add(AmbientSound.HORROR, fDrone)
        // composite scenes share the primitives above
        val countryside = volumes[AmbientSound.COUNTRYSIDE.ordinal]
        if (countryside > 0.001f) {
            out[0] += (fBirds[0] * 0.8f + fCrickets[0] * 0.5f + fWind[0] * 0.4f) * countryside
            out[1] += (fBirds[1] * 0.8f + fCrickets[1] * 0.5f + fWind[1] * 0.4f) * countryside
        }
        val rainforest = volumes[AmbientSound.RAINFOREST.ordinal]
        if (rainforest > 0.001f) {
            out[0] += (fRain[0] * 0.8f + fBirds[0] * 1.3f + fCrickets[0] * 0.7f) * rainforest
            out[1] += (fRain[1] * 0.8f + fBirds[1] * 1.3f + fCrickets[1] * 0.7f) * rainforest
        }
        tick++
    }

    private fun nextPink(): Float {
        val white = rng.nextFloat() * 2f - 1f
        pink[0] = 0.99886f * pink[0] + white * 0.0555179f
        pink[1] = 0.99332f * pink[1] + white * 0.0750759f
        pink[2] = 0.96900f * pink[2] + white * 0.1538520f
        pink[3] = 0.86650f * pink[3] + white * 0.3104856f
        pink[4] = 0.55000f * pink[4] + white * 0.5329522f
        pink[5] = -0.7616f * pink[5] - white * 0.0168980f
        val p = pink[0] + pink[1] + pink[2] + pink[3] + pink[4] + pink[5] + pink[6] + white * 0.5362f
        pink[6] = white * 0.115926f
        return p * 0.11f
    }
}
