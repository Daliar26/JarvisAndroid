package com.example.jarvis

class LocalEngine {
    companion object {
        init { System.loadLibrary("jarvis_native") }
    }
    private external fun nativeReply(input: String): String
    fun reply(input: String): String = nativeReply(input)
}
