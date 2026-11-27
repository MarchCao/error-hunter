package top.haice.errorhunter

import android.content.Context

/** 手动 DI 容器（设计书 §2：不使用 Hilt）。M0 骨架占位，M1 接入数据库/仓库。 */
class AppContainer(context: Context) {
    @Suppress("unused")
    val appContext: Context = context.applicationContext
}
