package com.raees.assistant

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * Har raat 02:00 par chalta hai: din ki baaton se yaadein nikal kar
 * memory me save karta hai, purani baatein 30 din se purani hon to
 * delete karta hai, aur online ho to server se sync karta hai.
 */
class DailySummaryWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        return try {
            val chats = MemoryRepository.todayChats(applicationContext)
            if (chats.isNotEmpty()) {
                MemoryRepository.extractFacts(applicationContext, chats)
            }
            val thirtyDaysAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
            RaeesDatabase.get(applicationContext).chatDao().deleteOlderThan(thirtyDaysAgo)
            val token = TokenStore.getToken(applicationContext)
            if (token.isNotBlank()) {
                MemoryRepository.syncToServer(
                    applicationContext,
                    TokenStore.getServer(applicationContext),
                    token
                )
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
