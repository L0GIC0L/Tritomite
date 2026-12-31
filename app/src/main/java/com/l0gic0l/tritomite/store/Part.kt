package com.l0gic0l.tritomite.store

import android.os.Build
import com.l0gic0l.tritomite.client.Jobs

/** What a part is for. */
enum class Trade(val label: String) { WRITING("Writing"), LISTENING("Listening") }

/**
 * The models that can be on the phone. [id] is what apps call them, so it never changes. [bytes] is the download, of which
 * the [files] are kept. Without an [url] it comes from the person or from another app.
 */
enum class Part(val id: String, val trade: Trade, val label: String, val about: String, val bytes: Long, val url: String?, val sha: String?, val files: List<String>) {
    TEXT(
        Jobs.PART_TEXT, Trade.WRITING, "Gemma 4 E2B", "Answers questions and makes sense of text. Takes about 3 GB of memory while it runs.", 2_588_147_712,
        // One fixed revision, not main: the file on main gets replaced by ones of another size.
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/6e5c4f1e395deb959c494953478fa5cec4b8008f/gemma-4-E2B-it.litertlm", null, listOf("gemma-4-E2B-it.litertlm"),
    ),
    TEXT_LARGE(
        Jobs.PART_TEXT_LARGE, Trade.WRITING, "Gemma 4 E4B", "The larger one: understands more, but is slower. For phones with 12 GB of memory.", 3_659_530_240,
        "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/28299f30ee4d43294517a4ac93abd6163412f07f/gemma-4-E4B-it.litertlm", null, listOf("gemma-4-E4B-it.litertlm"),
    ),
    OWN_TEXT(Jobs.PART_OWN_TEXT, Trade.WRITING, "Your own model", "A .litertlm file that is already on this phone", 0, null, null, listOf("imported.litertlm")),
    SPEECH(
        Jobs.PART_SPEECH, Trade.LISTENING, "English speech", "Writes down what is said in English", 104_337_827,
        "$SHERPA/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2", "17f945007b52ccd8b7200ffc7c5652e9e8e961dfdf479cefcabd06cf5703630b", listOf("model.int8.onnx", "tokens.txt"),
    ),
    SPEECH_LARGE(
        Jobs.PART_SPEECH_LARGE, Trade.LISTENING, "Speech in 25 languages", "The most exact, for English and European languages. Takes about three times as long.", 488_140_948,
        "$SHERPA/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2", "45894326b0394a80b928be7f80dad937e94275acd0ebbd8de356c95f4d539f9d", listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"),
    ),
    VOICES(
        Jobs.PART_VOICES, Trade.LISTENING, "Voice remover", "Cuts voices out and leaves music and noises", 48_623_481,
        "$SHERPA/source-separation-models/sherpa-onnx-spleeter-2stems-int8.tar.bz2", "c5dc8edfa08cc9a6d82670fcca15cfe671e446385e1a28c9da8c1816d238ea17", listOf("vocals.int8.onnx", "accompaniment.int8.onnx"),
    ),
    PAUSES(
        Jobs.PART_PAUSES, Trade.LISTENING, "Speaker finder", "Notices when someone else begins to speak", 6_958_444,
        "$SHERPA/speaker-segmentation-models/sherpa-onnx-pyannote-segmentation-3-0.tar.bz2", "24615ee884c897d9d2ba09bb4d30da6bb1b15e685065962db5b02e76e4996488", listOf("model.int8.onnx"),
    ),
    // The address is spelled like this.
    WHO(
        Jobs.PART_WHO, Trade.LISTENING, "Speaker matcher", "Tells one voice from another", 29_596_979,
        "$SHERPA/speaker-recongition-models/3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx", "98daf9bcf1c8abf3db374fec4c27a5eda7c58705bb3f180d057b085a72a88bb5", listOf("model.onnx"),
    ),
    SOUNDS(
        Jobs.PART_SOUNDS, Trade.LISTENING, "Sound finder", "Notices laughs, screams, animals and other sounds without words", 28_531_989,
        "$SHERPA/audio-tagging-models/sherpa-onnx-ced-tiny-audio-tagging-2024-04-19.tar.bz2", "84baf315b57d61aa69480c4fee878dab54cbc7be3e877db334e65d8b087e23c3", listOf("model.int8.onnx", "class_labels_indices.csv"),
    );

    val packed: Boolean get() = url?.endsWith(".tar.bz2") == true

    companion object {
        fun of(id: String?): Part? = entries.firstOrNull { it.id == id }

        /** The parts that can work on this phone. The engine that writes only exists for 64 bits. */
        val possible: List<Part> = entries.filter { it.trade != Trade.WRITING || Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() }
    }
}

private const val SHERPA = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
