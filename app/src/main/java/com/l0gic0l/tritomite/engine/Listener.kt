package com.l0gic0l.tritomite.engine

import com.k2fsa.sherpa.onnx.AudioTagging
import com.k2fsa.sherpa.onnx.AudioTaggingConfig
import com.k2fsa.sherpa.onnx.AudioTaggingModelConfig
import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.l0gic0l.tritomite.store.Part
import java.io.File
import java.io.InputStream
import java.io.OutputStream

class Words(val tokens: Array<String>, val times: FloatArray)
class Turns(val from: FloatArray, val to: FloatArray, val who: IntArray)
/** For each look, how many [marks] it has, and all of them in a row with how [sure] they are. */
class Heard(val count: IntArray, val marks: IntArray, val sure: FloatArray)

/** Runs the models that listen. One thing at a time; who calls sees to that. It ends early when its thread is interrupted. */
interface Listener {
    fun words(part: Part, sound: FloatArray, rate: Int): Words
    fun speakers(sound: FloatArray): Turns
    fun sounds(sound: FloatArray, wide: Int, step: Int): Heard
    fun noVoices(from: InputStream, frames: Int, rate: Int, to: OutputStream, onFar: (Long) -> Unit)
    fun close()
}

/** The real one, with sherpa-onnx. [file] says where the files of a part are. */
class SherpaListener(private val file: (Part, String) -> File) : Listener {
    private val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    private var loaded: Pair<Part, OfflineRecognizer>? = null

    private fun path(p: Part, name: String) = file(p, name).path

    private fun recognizer(p: Part): OfflineRecognizer = loaded?.takeIf { it.first == p }?.second ?: run {
        close()
        val tokens = path(p, "tokens.txt")
        val config = if (p == Part.SPEECH_LARGE) OfflineModelConfig(transducer = OfflineTransducerModelConfig(encoder = path(p, "encoder.int8.onnx"), decoder = path(p, "decoder.int8.onnx"), joiner = path(p, "joiner.int8.onnx")), tokens = tokens, modelType = "nemo_transducer", numThreads = threads)
        else OfflineModelConfig(nemo = OfflineNemoEncDecCtcModelConfig(model = path(p, "model.int8.onnx")), tokens = tokens, numThreads = threads)
        OfflineRecognizer(null, OfflineRecognizerConfig(modelConfig = config)).also { loaded = p to it }
    }

    override fun words(part: Part, sound: FloatArray, rate: Int): Words {
        val engine = recognizer(part)
        val stream = engine.createStream()
        try {
            stream.acceptWaveform(sound, rate)
            engine.decode(stream)
            return engine.getResult(stream).let { Words(it.tokens, it.timestamps) }
        } finally { stream.release() }
    }

    override fun speakers(sound: FloatArray): Turns {
        val engine = OfflineSpeakerDiarization(null, OfflineSpeakerDiarizationConfig(
            segmentation = OfflineSpeakerSegmentationModelConfig(pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(path(Part.PAUSES, "model.int8.onnx")), numThreads = threads),
            embedding = SpeakerEmbeddingExtractorConfig(model = path(Part.WHO, "model.onnx"), numThreads = threads),
            clustering = FastClusteringConfig(numClusters = -1, threshold = 0.6f), minDurationOn = 0.2f, minDurationOff = 0.4f,
        ))
        try {
            val all = engine.process(sound)
            return Turns(FloatArray(all.size) { all[it].start }, FloatArray(all.size) { all[it].end }, IntArray(all.size) { all[it].speaker })
        } finally { engine.release() }
    }

    override fun sounds(sound: FloatArray, wide: Int, step: Int): Heard {
        val engine = AudioTagging(null, AudioTaggingConfig(AudioTaggingModelConfig(ced = path(Part.SOUNDS, "model.int8.onnx"), numThreads = threads), path(Part.SOUNDS, "class_labels_indices.csv"), 40))
        try {
            val looks = (0..(sound.size - wide).coerceAtLeast(0) step step).map { from ->
                if (Thread.interrupted()) throw InterruptedException()
                val stream = engine.createStream()
                try { stream.acceptWaveform(sound.copyOfRange(from, minOf(from + wide, sound.size)), 16_000); engine.compute(stream).toList() } finally { stream.release() }
            }
            val row = looks.flatten()
            return Heard(IntArray(looks.size) { looks[it].size }, IntArray(row.size) { row[it].index }, FloatArray(row.size) { row[it].prob })
        } finally { engine.release() }
    }

    override fun noVoices(from: InputStream, frames: Int, rate: Int, to: OutputStream, onFar: (Long) -> Unit) =
        Separator.withoutVoices(from, frames, rate, path(Part.VOICES, "vocals.int8.onnx"), path(Part.VOICES, "accompaniment.int8.onnx"), threads, to, onFar)

    override fun close() { loaded?.second?.release(); loaded = null }
}
