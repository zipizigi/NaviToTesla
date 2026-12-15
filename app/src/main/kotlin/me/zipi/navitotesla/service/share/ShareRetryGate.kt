package me.zipi.navitotesla.service.share

/**
 * 전송에 실패한 목적지의 재전송 허용 여부.
 * 내비 알림은 초 단위로 갱신되므로 횟수와 간격을 제한하지 않으면 실패가 계속 반복됨.
 */
internal class ShareRetryGate(
    private val maxRetry: Int = 2,
    private val minIntervalMs: Long = 30_000L,
) {
    private var address: String? = null
    private var granted = 0
    private var nextAllowedAt = 0L

    @Synchronized
    fun onFailure(
        address: String,
        now: Long,
    ) {
        if (this.address != address) {
            this.address = address
            granted = 0
        }
        nextAllowedAt = now + minIntervalMs
    }

    @Synchronized
    fun reset() {
        address = null
        granted = 0
        nextAllowedAt = 0L
    }

    /**
     * 허용이면 몇 번째 재시도인지(1부터), 아니면 null.
     * 허용과 동시에 소비 — 진행 중인 재시도와 겹치는 알림이 또 통과하지 않게 함.
     */
    @Synchronized
    fun acquireRetry(
        address: String,
        now: Long,
    ): Int? {
        if (this.address != address || granted >= maxRetry || now < nextAllowedAt) return null
        granted++
        nextAllowedAt = now + minIntervalMs
        return granted
    }
}
