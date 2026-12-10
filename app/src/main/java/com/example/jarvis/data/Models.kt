package com.example.jarvis.data

enum class Role { USER, ASSISTANT, SYSTEM }

data class ChatMessage(val id: Long, val role: Role, val text: String, val time: Long)

data class Note(val id: Long, val text: String, val time: Long)

const val MAX_MESSAGES = 200
const val MAX_NOTES = 500
