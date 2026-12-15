package me.zipi.navitotesla.service.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareRetryGateTest {
    private val gate = ShareRetryGate(maxRetry = 2, minIntervalMs = 30_000L)
    private val address = "서울특별시 중구 세종대로 110"

    @Test
    fun `실패 이력이 없으면 재시도 대상이 아니다`() {
        assertNull(gate.acquireRetry(address, 0L))
    }

    @Test
    fun `실패 후 간격이 지나야 재시도한다`() {
        gate.onFailure(address, 1_000L)

        assertNull(gate.acquireRetry(address, 30_999L))
        assertEquals(1, gate.acquireRetry(address, 31_000L))
    }

    @Test
    fun `진행 중인 재시도와 겹치는 요청은 통과하지 못한다`() {
        gate.onFailure(address, 0L)

        assertEquals(1, gate.acquireRetry(address, 30_000L))
        assertNull(gate.acquireRetry(address, 31_000L))
    }

    @Test
    fun `재시도는 최대 횟수까지만 허용한다`() {
        gate.onFailure(address, 0L)
        assertEquals(1, gate.acquireRetry(address, 30_000L))
        gate.onFailure(address, 30_000L)
        assertEquals(2, gate.acquireRetry(address, 60_000L))
        gate.onFailure(address, 60_000L)

        assertNull(gate.acquireRetry(address, 600_000L))
    }

    @Test
    fun `다른 목적지는 재시도 대상이 아니고 횟수를 새로 센다`() {
        gate.onFailure(address, 0L)
        assertEquals(1, gate.acquireRetry(address, 30_000L))

        assertNull(gate.acquireRetry("다른 주소", 60_000L))
        gate.onFailure("다른 주소", 60_000L)
        assertEquals(1, gate.acquireRetry("다른 주소", 90_000L))
        assertNull(gate.acquireRetry(address, 90_000L))
    }

    @Test
    fun `reset 후에는 재시도하지 않는다`() {
        gate.onFailure(address, 0L)
        gate.reset()

        assertNull(gate.acquireRetry(address, 60_000L))
    }
}
