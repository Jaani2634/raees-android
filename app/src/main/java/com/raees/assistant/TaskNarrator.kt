package com.raees.assistant

/**
 * Har task ke start, progress aur finish par Raees bolta bhi hai aur
 * screen par status bhi dikhata hai. Jaise: "Call laga raha hun",
 * "SMS bhej diya", "Gaana chala diya". Koi task khamoshi se nahi hota.
 */
class TaskNarrator(private val listener: NarrationListener) {

    enum class Stage { STARTED, PROGRESS, FINISHED, FAILED }

    interface NarrationListener {
        fun onNarrate(stage: Stage, message: String)
    }

    fun started(message: String) = listener.onNarrate(Stage.STARTED, message)
    fun progress(message: String) = listener.onNarrate(Stage.PROGRESS, message)
    fun finished(message: String) = listener.onNarrate(Stage.FINISHED, message)
    fun failed(message: String) = listener.onNarrate(Stage.FAILED, message)
}
