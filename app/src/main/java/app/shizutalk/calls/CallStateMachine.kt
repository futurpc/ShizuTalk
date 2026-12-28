package app.shizutalk.calls

import app.shizutalk.data.Direction

object CallStateMachine {
    sealed interface Action {
        data class Start(val direction: Direction) : Action
        data object Stop : Action
        data object None : Action
    }

    fun next(previous: String, current: String): Action = when {
        previous == current -> Action.None
        current == "OFFHOOK" && previous == "RINGING" -> Action.Start(Direction.INCOMING)
        current == "OFFHOOK" && previous == "IDLE" -> Action.Start(Direction.OUTGOING)
        current == "IDLE" && previous == "OFFHOOK" -> Action.Stop

        else -> Action.None
    }

    fun remember(previous: String, current: String): String =
        if (previous == "OFFHOOK" && current == "RINGING") "OFFHOOK" else current
}
