package com.duckyesp.app.domain

import com.duckyesp.app.domain.exec.ExecEvent
import com.duckyesp.app.domain.exec.ExecState
import com.duckyesp.app.domain.exec.ExecutionControls
import com.duckyesp.app.domain.exec.ExecutionStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionStateMachineTest {
    private fun run(vararg events: ExecEvent, from: ExecState = ExecState.IDLE): ExecState =
        events.fold(from) { s, e -> ExecutionStateMachine.reduce(s, e) }

    @Test
    fun happyPath() {
        assertEquals(
            ExecState.COMPLETED,
            run(ExecEvent.BEGIN_TRANSFER, ExecEvent.TRANSFER_COMPLETE, ExecEvent.START, ExecEvent.PAUSE, ExecEvent.RESUME, ExecEvent.FINISHED)
        )
    }

    @Test
    fun invalidTransitionsAreRejected() {
        assertNull(ExecutionStateMachine.next(ExecState.IDLE, ExecEvent.START))
        assertNull(ExecutionStateMachine.next(ExecState.READY, ExecEvent.PAUSE))
        assertNull(ExecutionStateMachine.next(ExecState.RUNNING, ExecEvent.RESUME))
        assertNull(ExecutionStateMachine.next(ExecState.PAUSED, ExecEvent.FINISHED))
        assertNull(ExecutionStateMachine.next(ExecState.RECEIVING, ExecEvent.START))
        assertEquals(ExecState.IDLE, run(ExecEvent.START))
    }

    @Test
    fun abortOnlyChangesActiveStates() {
        assertEquals(ExecState.ABORTED, run(ExecEvent.ABORT, from = ExecState.RUNNING))
        assertEquals(ExecState.ABORTED, run(ExecEvent.ABORT, from = ExecState.PAUSED))
        assertEquals(ExecState.READY, run(ExecEvent.ABORT, from = ExecState.READY))
        assertEquals(ExecState.IDLE, run(ExecEvent.ABORT, from = ExecState.IDLE))
        assertEquals(ExecState.COMPLETED, run(ExecEvent.ABORT, from = ExecState.COMPLETED))
    }

    @Test
    fun terminalStatesCanRestartOrReload() {
        for (s in listOf(ExecState.COMPLETED, ExecState.STOPPED, ExecState.ABORTED, ExecState.ERROR)) {
            assertEquals(ExecState.RUNNING, run(ExecEvent.START, from = s))
            assertEquals(ExecState.RECEIVING, run(ExecEvent.BEGIN_TRANSFER, from = s))
            assertTrue(s.isTerminal)
        }
    }

    @Test
    fun failedTransferReturnsToIdle() {
        assertEquals(ExecState.IDLE, run(ExecEvent.BEGIN_TRANSFER, ExecEvent.TRANSFER_FAILED))
        assertEquals(ExecState.IDLE, run(ExecEvent.RESET, from = ExecState.RUNNING))
    }

    @Test
    fun stopAndFailFromRunning() {
        assertEquals(ExecState.STOPPED, run(ExecEvent.STOP, from = ExecState.RUNNING))
        assertEquals(ExecState.STOPPED, run(ExecEvent.STOP, from = ExecState.PAUSED))
        assertEquals(ExecState.ERROR, run(ExecEvent.FAIL, from = ExecState.RUNNING))
    }

    @Test
    fun controlsFollowState() {
        val idle = ExecutionControls.forState(ExecState.IDLE, connected = true, scriptSelected = true)
        assertTrue(idle.canStart)
        assertFalse(idle.canPause)
        assertFalse(idle.canStop)
        val running = ExecutionControls.forState(ExecState.RUNNING, connected = true, scriptSelected = true)
        assertFalse(running.canStart)
        assertTrue(running.canPause)
        assertFalse(running.canResume)
        assertTrue(running.canStop)
        assertTrue(running.canAbort)
        val paused = ExecutionControls.forState(ExecState.PAUSED, connected = true, scriptSelected = true)
        assertTrue(paused.canResume)
        assertFalse(paused.canPause)
        val receiving = ExecutionControls.forState(ExecState.RECEIVING, connected = true, scriptSelected = true)
        assertFalse(receiving.canStart)
        val offline = ExecutionControls.forState(ExecState.RUNNING, connected = false, scriptSelected = true)
        assertFalse(offline.canPause || offline.canStop || offline.canStart || offline.canAbort)
        val noScript = ExecutionControls.forState(ExecState.IDLE, connected = true, scriptSelected = false)
        assertFalse(noScript.canStart)
    }

    @Test
    fun stateIdsMatchFirmware() {
        assertEquals(0, ExecState.IDLE.id)
        assertEquals(2, ExecState.RUNNING.id)
        assertEquals(6, ExecState.ABORTED.id)
        assertEquals(8, ExecState.RECEIVING.id)
        assertEquals(ExecState.PAUSED, ExecState.fromId(3))
        assertNull(ExecState.fromId(42))
    }
}
