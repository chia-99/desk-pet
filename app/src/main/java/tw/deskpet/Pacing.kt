package tw.deskpet

/**
 * 省電：決定下一幀要等多久。寵物在動的時候跟著螢幕更新（每秒 60–120 次），
 * 站著、睡覺、待機時每秒只更新約 10 次，坐鞦韆約 30 次，看起來一樣，但少做很多事。
 */
object Pacing {
    const val REST_MS = 100L
    const val SWING_MS = 33L
    const val HIDDEN_MS = 500L
    /** 冒音符、提醒卡晃動：每秒約 20 次就夠順 */
    const val FX_MS = 50L

    private val RESTING = setOf(PetState.IDLE, PetState.SLEEP, PetState.STANDBY, PetState.HOLD)

    /**
     * @param states 每隻寵物的狀態
     * @param onSwing 有寵物坐在鞦韆上（要擺）
     * @param busy 輪盤、面板、睡眠提醒開著，或有動畫在播（拖曳、手電筒開燈、自訂圖片）
     * @param hidden 全螢幕時整個藏起來
     * @param fx 有小動畫在播（放音樂冒音符、提醒卡快到時間在晃）
     * @return 0 = 下一幀馬上更新，否則等幾毫秒
     */
    fun delayMs(states: List<PetState>, onSwing: Boolean, busy: Boolean, hidden: Boolean, fx: Boolean = false): Long = when {
        hidden -> HIDDEN_MS
        busy -> 0L
        states.any { it !in RESTING } -> 0L
        onSwing -> SWING_MS
        fx -> FX_MS
        else -> REST_MS
    }
}
