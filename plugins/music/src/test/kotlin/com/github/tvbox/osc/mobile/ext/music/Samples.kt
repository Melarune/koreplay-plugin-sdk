package com.github.tvbox.osc.mobile.ext.music

internal object Samples {
    fun text(name: String): String {
        val stream = Samples::class.java.classLoader?.getResourceAsStream("samples/$name")
            ?: error("缺少测试样本：$name")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }
}
