package com.thomas0maged.relay.data

import com.squareup.duktape.Duktape

/** Runs a snippet of JavaScript on the phone with Duktape and returns what it evaluates to. */
object JsSandbox {
    fun run(code: String): String {
        if (code.isBlank()) return "مفيش كود"
        val d = Duktape.create()
        return try {
            val out = d.evaluate(code)
            when (out) {
                null -> "null"
                else -> out.toString()
            }
        } catch (e: Throwable) {
            "خطأ: " + (e.message ?: e.javaClass.simpleName)
        } finally {
            try {
                d.close()
            } catch (e: Throwable) {
            }
        }
    }
}
