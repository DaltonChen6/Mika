package com.wangzan101.mika.task.ui

import com.wangzan101.mika.core.trigger.MemoryTriggerStore
import com.wangzan101.mika.core.trigger.TriggerDefinition
import com.wangzan101.mika.core.trigger.TriggerSnapshot
import com.wangzan101.mika.core.trigger.TriggerWindow
import com.wangzan101.mika.core.trigger.TriggerWindowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 计划页的分段与行状态:一次性计划到点被认领后 enabled 已是 false,但这一次还在跑,不能算已完成/已暂停。 */
class PlanSectionTest {
    private fun oneShot(enabled: Boolean = true, nextAtMs: Long = 1_000L) =
        TriggerDefinition(id = "once", threadId = "thread", goal = "提醒我", nextAtMs = nextAtMs, enabled = enabled)

    private fun window(state: TriggerWindowState, dueAtMs: Long) =
        TriggerWindow(triggerId = "once", dueAtMs = dueAtMs, claimedAtMs = dueAtMs, state = state)

    // 和调度器一样:一次性计划到点被 claimDue 认领,enabled 置 false;派发后窗口是 Dispatched
    private fun claimedOneShot(due: Long, state: TriggerWindowState): TriggerSnapshot {
        val store = MemoryTriggerStore(TriggerSnapshot(listOf(oneShot(nextAtMs = due)), emptyList()))
        val claimed = store.claimDue(due).single()
        store.mark(claimed.key, state)
        return store.snapshot()
    }

    @Test fun dispatchedOneShotIsRunningNotCompleted() {
        val due = 1_000L
        val snapshot = claimedOneShot(due, TriggerWindowState.Dispatched)
        val plan = snapshot.triggers.single()
        val last = snapshot.windows.single()

        assertFalse("认领后一次性计划已被调度器关掉", plan.enabled)
        assertEquals(TriggerWindowState.Dispatched, last.state)
        assertEquals(PlanSection.Running, planSection(plan, snapshot.windows, due + 1))
        assertNotEquals(PlanSection.Completed, planSection(plan, snapshot.windows, due + 1))
        assertEquals(PlanRowStatus.RunningNow, planRowStatus(plan, last))
    }

    @Test fun claimedAndActionDispatchedOneShotsAreRunningToo() {
        val due = 1_000L
        for (state in listOf(TriggerWindowState.Claimed, TriggerWindowState.ActionDispatched)) {
            val snapshot = claimedOneShot(due, state)
            val plan = snapshot.triggers.single()
            assertEquals(state.name, PlanSection.Running, planSection(plan, snapshot.windows, due + 1))
            assertEquals(state.name, PlanRowStatus.RunningNow, planRowStatus(plan, snapshot.windows.single()))
        }
    }

    // 用户手动暂停的计划(还没到点、循环计划)照旧归已停止;没有窗口时行状态仍是已暂停
    @Test fun pausedPlansStayStopped() {
        val pausedOnce = oneShot(enabled = false, nextAtMs = 5_000L)
        assertEquals(PlanSection.Stopped, planSection(pausedOnce, emptyList(), 1_000L))
        assertEquals(PlanRowStatus.Paused, planRowStatus(pausedOnce, null))

        val pausedInterval = pausedOnce.copy(id = "interval", intervalMs = 60_000L)
        assertEquals(PlanSection.Stopped, planSection(pausedInterval, emptyList(), 1_000L))
        assertEquals(PlanRowStatus.Paused, planRowStatus(pausedInterval, null))
    }

    // 真正跑完送达的一次性计划(送达后调度器会删掉,这里按删前快照)照旧归已完成
    @Test fun finishedOneShotStaysCompleted() {
        val due = 1_000L
        val plan = oneShot(enabled = false, nextAtMs = due)
        val delivered = window(TriggerWindowState.Delivered, due)
        assertEquals(PlanSection.Completed, planSection(plan, listOf(delivered), due + 1))
        assertEquals(PlanRowStatus.Done, planRowStatus(plan, delivered))
    }
}
