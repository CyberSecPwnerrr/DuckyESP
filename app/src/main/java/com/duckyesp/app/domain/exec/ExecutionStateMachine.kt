package com.duckyesp.app.domain.exec

enum class ExecState(val id: Int) {
    IDLE(0),
    READY(1),
    RUNNING(2),
    PAUSED(3),
    COMPLETED(4),
    STOPPED(5),
    ABORTED(6),
    ERROR(7),
    RECEIVING(8);

    val isTerminal: Boolean get() = this == COMPLETED || this == STOPPED || this == ABORTED || this == ERROR
    val isActive: Boolean get() = this == RUNNING || this == PAUSED

    companion object {
        fun fromId(id: Int): ExecState? = entries.firstOrNull { it.id == id }
    }
}

enum class ExecEvent {
    BEGIN_TRANSFER,
    TRANSFER_COMPLETE,
    TRANSFER_FAILED,
    START,
    PAUSE,
    RESUME,
    STOP,
    ABORT,
    FINISHED,
    FAIL,
    RESET
}

object ExecutionStateMachine {
    fun next(from: ExecState, event: ExecEvent): ExecState? {
        if (event == ExecEvent.RESET) return ExecState.IDLE
        if (event == ExecEvent.ABORT) {
            return if (from.isActive) ExecState.ABORTED else from
        }
        return when (from) {
            ExecState.IDLE -> if (event == ExecEvent.BEGIN_TRANSFER) ExecState.RECEIVING else null
            ExecState.RECEIVING -> when (event) {
                ExecEvent.TRANSFER_COMPLETE -> ExecState.READY
                ExecEvent.TRANSFER_FAILED -> ExecState.IDLE
                ExecEvent.BEGIN_TRANSFER -> ExecState.RECEIVING
                else -> null
            }
            ExecState.READY -> when (event) {
                ExecEvent.START -> ExecState.RUNNING
                ExecEvent.BEGIN_TRANSFER -> ExecState.RECEIVING
                else -> null
            }
            ExecState.RUNNING -> when (event) {
                ExecEvent.PAUSE -> ExecState.PAUSED
                ExecEvent.STOP -> ExecState.STOPPED
                ExecEvent.FINISHED -> ExecState.COMPLETED
                ExecEvent.FAIL -> ExecState.ERROR
                else -> null
            }
            ExecState.PAUSED -> when (event) {
                ExecEvent.RESUME -> ExecState.RUNNING
                ExecEvent.STOP -> ExecState.STOPPED
                else -> null
            }
            ExecState.COMPLETED, ExecState.STOPPED, ExecState.ABORTED, ExecState.ERROR -> when (event) {
                ExecEvent.START -> ExecState.RUNNING
                ExecEvent.BEGIN_TRANSFER -> ExecState.RECEIVING
                else -> null
            }
        }
    }

    fun canApply(from: ExecState, event: ExecEvent): Boolean = next(from, event) != null

    fun reduce(from: ExecState, event: ExecEvent): ExecState = next(from, event) ?: from
}

data class ExecutionControls(
    val canStart: Boolean,
    val canPause: Boolean,
    val canResume: Boolean,
    val canStop: Boolean,
    val canAbort: Boolean
) {
    companion object {
        fun forState(state: ExecState, connected: Boolean, scriptSelected: Boolean): ExecutionControls {
            if (!connected) return ExecutionControls(false, false, false, false, false)
            return ExecutionControls(
                canStart = scriptSelected && (state == ExecState.IDLE || ExecutionStateMachine.canApply(state, ExecEvent.START)),
                canPause = ExecutionStateMachine.canApply(state, ExecEvent.PAUSE),
                canResume = ExecutionStateMachine.canApply(state, ExecEvent.RESUME),
                canStop = ExecutionStateMachine.canApply(state, ExecEvent.STOP),
                canAbort = state.isActive
            )
        }
    }
}
