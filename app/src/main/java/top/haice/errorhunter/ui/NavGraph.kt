package top.haice.errorhunter.ui

object Routes {
    const val ONBOARDING = "onboarding"
    const val PARENT_HOME = "parent_home"
    const val CAPTURE = "capture"
    const val CONFIRM = "confirm/{questionId}"
    const val LIBRARY = "library"
    const val DETAIL = "detail/{questionId}"
    const val STUDENT_HOME = "student_home"
    const val REVIEW = "review/{questionId}"
    const val REVIEW_HOME = "review_home"
    const val PDF = "pdf"
    const val BATCHES = "batches"
    const val BATCH_DETAIL = "batch/{batchId}"
    const val SETTINGS = "settings"
    const val TEXTBOOKS = "textbooks"
    const val TEXTBOOK_DETAIL = "textbook/{textbookId}"
    const val TEXTBOOK_READER = "textbook_reader/{textbookId}"

    fun textbookDetail(textbookId: String) = "textbook/$textbookId"
    fun textbookReader(textbookId: String, page: Int? = null) =
        if (page == null) "textbook_reader/$textbookId" else "textbook_reader/$textbookId?page=$page"

    fun confirm(questionId: String) = "confirm/$questionId"
    fun detail(questionId: String) = "detail/$questionId"
    fun review(questionId: String) = "review/$questionId"
    fun batch(batchId: String) = "batch/$batchId"
}
