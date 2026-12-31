package com.l0gic0l.tritomite.engine

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.l0gic0l.tritomite.store.Trouble
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What to write. [history] has what was asked and answered before, in turn. */
data class Wish(val system: String, val prompt: String, val history: List<Pair<String, String>> = emptyList(), val temperature: Double = 0.1, val most: Int? = null)

/** How many tokens a question and its answer have together. */
const val ROOM = 4096
/** What an app hears whose question leaves no room for an answer. */
const val TOO_LONG = "This is too long for the model. Try it with a shorter text."

/** Runs a model that writes. One thing at a time; who calls sees to that. */
interface Writer {
    /** Loads [model], unless it is loaded already, and says what it runs on. */
    suspend fun load(model: File, gpu: Boolean): String
    /** Writes, and hands over each piece as it comes. */
    suspend fun write(wish: Wish, onPiece: (String) -> Unit)
    fun close()
}

/** The real one, with LiteRT-LM. */
class LiteRtWriter(private val cache: File) : Writer {
    private var engine: Engine? = null
    private var loaded: String? = null
    private var on = ""

    override suspend fun load(model: File, gpu: Boolean): String = withContext(Dispatchers.Default) {
        // With its date: a model may come again under the name of the loaded one.
        val key = "${model.path}|${model.lastModified()}|$gpu"
        if (engine != null && loaded == key) return@withContext on
        close()
        var last: Throwable? = null
        for ((name, backend) in listOfNotNull(if (gpu) "GPU" to { Backend.GPU() } else null, "CPU" to { Backend.CPU() })) {
            try {
                engine = Engine(EngineConfig(modelPath = model.path, backend = backend(), maxNumTokens = ROOM, cacheDir = cache.path)).also { it.initialize() }
                loaded = key
                on = name
                return@withContext name
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Without its library too, which some phones have none for.
                Log.w("Tritomite", "The model does not start on the $name", e)
                last = e
            }
        }
        throw Trouble("The model could not be loaded: ${last?.message}", last)
    }

    override suspend fun write(wish: Wish, onPiece: (String) -> Unit) {
        val e = engine ?: throw Trouble("No model is loaded")
        val talk = e.createConversation(ConversationConfig(
            systemInstruction = Contents.of(wish.system),
            initialMessages = wish.history.flatMap { (asked, said) -> listOf(Message.user(asked), Message.model(said)) },
            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = wish.temperature, seed = 7),
            thinkingConfig = ThinkingConfig(enableThinking = false),
        ))
        try {
            talk.sendMessageAsync(wish.prompt, emptyMap(), null, null, null, wish.most).collect { m ->
                onPiece(m.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text })
            }
        } catch (c: CancellationException) {
            // Or the model would go on behind everyone's back.
            runCatching { talk.cancelProcess() }
            throw c
        } catch (t: Throwable) {
            throw if (Regex("(?i)too long|exceed|(max\\w*|limit)\\W.*tokens?|tokens?\\W.*(max|limit)").containsMatchIn(t.message.orEmpty())) Trouble(TOO_LONG, t) else t
        } finally {
            talk.close()
        }
    }

    override fun close() {
        engine?.close()
        engine = null
        loaded = null
    }
}
