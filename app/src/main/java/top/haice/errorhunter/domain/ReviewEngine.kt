package top.haice.errorhunter.domain

import java.time.LocalDate

/** 设计书 §7：延迟复习规则（替代 SM-2）。初始目标 D1/D3/D7/D14 四次独立做对。 */
object ReviewEngine {
    /** 阶段晋级后的间隔天数：stage 1→2 天，2→4 天，3→7 天；stage 4 已掌握。 */
    val INTERVAL_DAYS = mapOf(1 to 2L, 2 to 4L, 3 to 7L)

    const val MAX_STAGE = 4

    enum class ReviewResult { SOLO_OK, HINT_OK, WRONG, UNKNOWN }

    data class Transition(val stageAfter: Int, val nextReviewDate: LocalDate?, val status: String)

    /**
     * @param stageBefore 当前阶段 0..4
     * @param result 本次结果；UNKNOWN（不会）按做错处理
     * @param hintUsed 打开过提示则不能记独立做对
     * @param answerRevealed 打开过答案则不能记独立做对
     * @param today 实际完成日（家庭时区）
     */
    fun apply(
        stageBefore: Int,
        result: ReviewResult,
        hintUsed: Boolean,
        answerRevealed: Boolean,
        today: LocalDate,
    ): Transition {
        val independentOk = result == ReviewResult.SOLO_OK && !hintUsed && !answerRevealed
        return when {
            independentOk -> {
                val next = stageBefore + 1
                if (next >= MAX_STAGE) {
                    Transition(MAX_STAGE, null, "MASTERED")
                } else {
                    val days = INTERVAL_DAYS.getValue(next)
                    Transition(next, today.plusDays(days), "DUE")
                }
            }
            result == ReviewResult.HINT_OK -> {
                // 提示后做对：不晋级，次日再练；stage≥2 降至 1
                val next = if (stageBefore >= 2) 1 else stageBefore
                Transition(next, today.plusDays(1), "DUE")
            }
            else -> {
                // 做错 / 不会 / 看答案后才做对：stage=0，次日到期
                Transition(0, today.plusDays(1), "DUE")
            }
        }
    }

    /** 首次确认（或新错题再次发生）：stage=0，次日到期。 */
    fun initial(today: LocalDate): Transition = Transition(0, today.plusDays(1), "DUE")

    /** stage 2 或 3 标“暂时掌握”；stage 4 “已掌握”。 */
    fun stageLabel(stage: Int): String = when (stage) {
        0, 1 -> "待巩固"
        2, 3 -> "暂时掌握"
        4 -> "已掌握"
        else -> "待巩固"
    }
}
