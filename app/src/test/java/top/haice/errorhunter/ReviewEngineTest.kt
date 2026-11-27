package top.haice.errorhunter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.haice.errorhunter.domain.ReviewEngine
import java.time.LocalDate

/** 设计书 §7 / 验收 T08、T09：固定时钟 D1/D3/D7/D14 与异常情况。 */
class ReviewEngineTest {
    private val day0 = LocalDate.of(2026, 11, 27)

    @Test fun `initial is stage 0 due tomorrow`() {
        val t = ReviewEngine.initial(day0)
        assertEquals(0, t.stageAfter)
        assertEquals(LocalDate.of(2026, 11, 28), t.nextReviewDate)
        assertEquals("DUE", t.status)
    }

    @Test fun `four solo oks reach mastered D1 D3 D7 D14`() {
        var stage = 0
        var day = day0
        val expectedNext = listOf(
            LocalDate.of(2026, 11, 29), // stage1: +2d
            LocalDate.of(2026, 12, 3),  // stage2: +4d
            LocalDate.of(2026, 12, 10), // stage3: +7d
            null, // stage4 mastered
        )
        for (i in 0..3) {
            val t = ReviewEngine.apply(stage, ReviewEngine.ReviewResult.SOLO_OK, false, false, day)
            stage = t.stageAfter
            assertEquals(i + 1, stage)
            assertEquals(expectedNext[i], t.nextReviewDate)
            if (t.nextReviewDate != null) day = t.nextReviewDate!!
        }
        assertEquals(4, stage)
        assertNull(ReviewEngine.apply(3, ReviewEngine.ReviewResult.SOLO_OK, false, false, day).nextReviewDate)
    }

    @Test fun `overdue completion counts from actual day`() {
        // D7 应在 12/3 到期，逾期到 12/6 才做对：下一间隔从 12/6 起算 +7 天
        val t = ReviewEngine.apply(2, ReviewEngine.ReviewResult.SOLO_OK, false, false, LocalDate.of(2026, 12, 6))
        assertEquals(3, t.stageAfter)
        assertEquals(LocalDate.of(2026, 12, 13), t.nextReviewDate)
    }

    @Test fun `hint ok does not advance and demotes stage 2 to 1`() {
        val t = ReviewEngine.apply(2, ReviewEngine.ReviewResult.HINT_OK, true, false, day0)
        assertEquals(1, t.stageAfter)
        assertEquals(LocalDate.of(2026, 11, 28), t.nextReviewDate)
        val t0 = ReviewEngine.apply(0, ReviewEngine.ReviewResult.HINT_OK, true, false, day0)
        assertEquals(0, t0.stageAfter)
    }

    @Test fun `wrong or unknown resets to stage 0`() {
        val t = ReviewEngine.apply(3, ReviewEngine.ReviewResult.WRONG, false, false, day0)
        assertEquals(0, t.stageAfter)
        assertEquals(LocalDate.of(2026, 11, 28), t.nextReviewDate)
        val u = ReviewEngine.apply(3, ReviewEngine.ReviewResult.UNKNOWN, false, false, day0)
        assertEquals(0, u.stageAfter)
    }

    @Test fun `revealed answer cannot count as solo ok`() {
        val t = ReviewEngine.apply(1, ReviewEngine.ReviewResult.SOLO_OK, false, true, day0)
        assertEquals(0, t.stageAfter)
    }

    @Test fun `stage labels`() {
        assertEquals("待巩固", ReviewEngine.stageLabel(0))
        assertEquals("暂时掌握", ReviewEngine.stageLabel(2))
        assertEquals("已掌握", ReviewEngine.stageLabel(4))
    }
}
