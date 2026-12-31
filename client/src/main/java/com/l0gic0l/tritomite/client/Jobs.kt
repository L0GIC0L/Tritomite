package com.l0gic0l.tritomite.client

/** The names that apps and Tritomite have to agree on. This file is the same in all of them. */
object Jobs {
    /** Raised when apps can ask for something that an older Tritomite does not know. */
    const val VERSION = 4

    /**
     * Writes a text. Settings: [SYSTEM], [PROMPT], [HISTORY] with what was asked and answered in turn, [TEMPERATURE] and
     * [MOST] tokens, and [FORM]. Result: [TEXT]; until then the pieces of it. What is asked and the answer share [ROOM].
     */
    const val WRITE = "write"
    /**
     * Since 4: [WRITE] about a picture, which comes through the input as a JPEG or PNG of up to [PICTURE] bytes. A longer side of
     * about 1000 is plenty. Not every model can; then it fails and says so.
     */
    const val LOOK = "look"
    const val PICTURE = 8_000_000
    /** Hears words in one channel of floats, no more than half a minute. Settings: [PART], [RATE]. Result: [TOKENS] and [TIMES] in seconds. */
    const val WORDS = "words"
    /** Tells who speaks when in one channel of floats at 16 kHz. Result: [FROM] and [TO] in seconds, and [WHO]. */
    const val SPEAKERS = "speakers"
    /** Names sounds in one channel of floats at 16 kHz, looking at [WIDE] samples every [STEP]. Result: for each look [COUNT] marks, with [MARKS] and [SURE] of all looks in a row. */
    const val SOUNDS = "sounds"
    /** Takes the voices out of 16-bit sound in two channels at [RATE], and gives as much back. Settings: [FRAMES]. */
    const val NO_VOICES = "no_voices"
    /** Hands over a file that an app has fetched for itself. Settings: [PART], [FILE], [SIZE], and [NAME] for people. */
    const val GIVE = "give"

    /**
     * Since 3, for every job: true for work in the background that nobody is waiting for. It lets all others go ahead. An older
     * Tritomite takes no notice.
     */
    const val LATER = "later"

    const val SYSTEM = "system"
    const val PROMPT = "prompt"
    const val HISTORY = "history"
    const val TEMPERATURE = "temperature"
    const val MOST = "most"
    /**
     * Since 4: a JSON schema that the answer has to fit. Ask for JSON in the prompt as well, and read the answer with care: an
     * older Tritomite takes no notice, some models can't be held to it, and [MOST] can end it in the middle.
     */
    const val FORM = "form"
    const val TEXT = "text"
    const val PART = "part"
    const val RATE = "rate"
    const val FRAMES = "frames"
    const val TOKENS = "tokens"
    const val TIMES = "times"
    const val FROM = "from"
    const val TO = "to"
    const val WHO = "who"
    const val WIDE = "wide"
    const val STEP = "step"
    const val COUNT = "count"
    const val MARKS = "marks"
    const val SURE = "sure"
    const val FILE = "file"
    const val SIZE = "size"
    const val NAME = "name"

    // Of the state.
    const val VERSION_KEY = "version"
    /** The parts that can work now. */
    const val READY = "ready"
    /** The name of the model that writes. */
    const val MODEL = "model"
    /** What the writing model runs on, once it is loaded. */
    const val RUNS_ON = "runs_on"
    const val LOADING = "loading"
    /** Since 3: how many tokens a question and its answer have together. English has about four letters in each. */
    const val ROOM = "room"

    // The parts. Each is a model, or a few that belong together.
    /** Also told as ready when only [PART_TEXT_LARGE] is, as apps older than that one ask for this to see whether Tritomite writes. */
    const val PART_TEXT = "text"
    /** Since 2. */
    const val PART_TEXT_LARGE = "text_large"
    const val PART_OWN_TEXT = "own_text"
    const val PART_SPEECH = "speech"
    const val PART_SPEECH_LARGE = "speech_large"
    const val PART_VOICES = "voices"
    const val PART_PAUSES = "pauses"
    const val PART_WHO = "who"
    const val PART_SOUNDS = "sounds"
}
