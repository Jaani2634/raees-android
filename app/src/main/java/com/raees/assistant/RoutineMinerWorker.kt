package com.raees.assistant

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Step 4 (v0.1.9): routine mining raat ko charging par.
 *
 * Har 24 ghante mein aik dafa chalta hai, sirf jab phone charging par
 * ho (Constraints.requiresCharging), taake din mein battery na khaye
 * (plan Section 2 D.14). Kaam: clusters nikalo, suggestions banao,
 * purani suggestions expire karo. Sab kuch offline, phone par.
 */
class RoutineMinerWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        return try {
            val (clusters, links) = RoutineMiner.mineAll(applicationContext)
            val made = RoutineSuggester.suggestFromClusters(applicationContext)
            RoutineSuggester.expireOld(applicationContext)
            Log.d(TAG, "night mine done clusters=${clusters.size} links=${links.size} new suggestions=${made.size}")
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "night mine failed: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "RaeesRoutineMiner"
        private const val WORK_NAME = "raees_routine_miner"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .build()
            val request = PeriodicWorkRequestBuilder<RoutineMinerWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
            )
            Log.d(TAG, "routine miner scheduled (24h, charging par)")
        }
    }
}
