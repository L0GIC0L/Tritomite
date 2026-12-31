package com.l0gic0l.tritomite.engine

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.l0gic0l.tritomite.store.Trouble
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What to write. [history] has what was asked and answered before, in turn. With a [form], a JSON schema, the answer is JSON that fits it. The question can be about a [picture], a JPEG or PNG. */
class Wish(val system: String, val prompt: String, val history: List<Pair<String, String>> = emptyList(), val temperature: Double = 0.1, val most: Int? = null, val form: String? = null, val picture: ByteArray? = null)

/** What an app hears whose picture the model can't look at. */
const val BLIND = "The model can't look at pictures here. Another model in Tritomite may be able to."

/** How many tokens a question and its answer have together. */
const val ROOM = 4096
/** What an app hears whose question leaves no room for an answer. */
const val TOO_LONG = "This is too long for the model. Try it with a shorter text."

/** Runs a model that writes. One thing at a time; who calls sees to that. */
interface Writer {
    /** Loads [model], unless it is loaded already, and says what it runs on. Only a model that is loaded so that it [sees] can look at pictures. */
    suspend fun load(model: File, gpu: Boolean, sees: Boolean = false): String
    /** Writes, and hands over each piece as it comes. */
    suspend fun write(wish: Wish, onPiece: (String) -> Unit)
    fun close()
}

/** The real one, with LiteRT-LM. */
class LiteRtWriter(private val cache: File) : Writer {
    private var engine: Engine? = null
    private var loaded: String? = null
    private var on = ""
    private var seeing = false

    override suspend fun load(model: File, gpu: Boolean, sees: Boolean): String = withContext(Dispatchers.Default) {
        // With its date: a model may come again under the name of the loaded one.
        val key = "${model.path}|${model.lastModified()}|$gpu"
        if (engine != null && loaded == key && (seeing || !sees)) return@withContext on
        close()
        var last: Throwable? = null
        // The eyes of some models only work on the graphics chip, whatever the rest runs on.
        val ways = (if (gpu) listOf("GPU", "CPU") else listOf("CPU")).flatMap { main -> if (sees) listOf(main to "GPU", main to "CPU") else listOf(main to null) }
        fun backend(name: String) = if (name == "GPU") Backend.GPU() else Backend.CPU()
        for ((name, eyes) in ways) {
            try {
                engine = Engine(EngineConfig(modelPath = model.path, backend = backend(name), visionBackend = eyes?.let(::backend), maxNumTokens = ROOM, maxNumImages = if (sees) 1 else null, cacheDir = cache.path)).also { it.initialize() }
                loaded = key
                on = name
                seeing = sees
                return@withContext name
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Without its library too, which some phones have none for.
                Log.w("Tritomite", "The model does not start on the $name" + eyes?.let { ", eyes on the $it" }.orEmpty(), e)
                last = e
            }
        }
        if (sees) throw Trouble(BLIND, last)
        throw Trouble("The model could not be loaded: ${last?.message}", last)
    }

    override suspend fun write(wish: Wish, onPiece: (String) -> Unit) {
        if (wish.form == null) return say(wish, onPiece)
        var begun = false
        try {
            say(wish) { begun = true; onPiece(it) }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            if (begun || t is Trouble) throw t
            // Not every model can be held to a form. Then it goes without, as what is asked for says the same in words.
            Log.w("Tritomite", "The model does not take the form", t)
            say(Wish(wish.system, wish.prompt, wish.history, wish.temperature, wish.most, picture = wish.picture), onPiece)
        }
    }

    private suspend fun say(wish: Wish, onPiece: (String) -> Unit) {
        val e = engine ?: throw Trouble("No model is loaded")
        val talk = e.createConversation(ConversationConfig(
            systemInstruction = Contents.of(wish.system),
            initialMessages = wish.history.flatMap { (asked, said) -> listOf(Message.user(asked), Message.model(said)) },
            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = wish.temperature, seed = 7),
            thinkingConfig = ThinkingConfig(enableThinking = false),
            enableResponseFormat = wish.form != null,
        ))
        try {
            talk.sendMessageAsync(Contents.of(listOfNotNull(wish.picture?.let { Content.ImageBytes(it) }, Content.Text(wish.prompt))), emptyMap(), null, null, null, wish.most, null, wish.form?.let { ResponseFormat.json(it) }).collect { m ->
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
        seeing = false
    }
}
