@file:OptIn(
  ExperimentalTraceProcessorApi::class,
  ExperimentalTraceProcessorApi::class,
  ExperimentalMetricApi::class
)

package com.example.perfetto

import android.os.Bundle
import androidx.benchmark.MetricResult
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.runServer
import androidx.benchmark.traceprocessor.ExperimentalTraceProcessorApi
import androidx.benchmark.traceprocessor.PerfettoTrace
import androidx.benchmark.traceprocessor.TraceProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class FunWithPerfetto {

  @Test
  fun queryPerfetto() {
    val step0TraceFile = copyTestAssetToCache("step0-AccelerateHeavyScreenBenchmark.perfetto-trace")
    val step3TraceFile = copyTestAssetToCache("step3-AccelerateHeavyScreenBenchmark.perfetto-trace")

    val (step0Measurements, step3Measurements) = TraceProcessor.runServer {
      queryFrameMeasurements(step0TraceFile) to queryFrameMeasurements(step3TraceFile)
    }

    val renderStep: Step.() -> String = {
      """
        p50 = ${p(50)}, p90 = ${p(90)}, p95 = ${p(95)}, p99 = ${p(99)}
        $data
      """.trimIndent()
    }

    val benchmarkResult = """Before
    ${renderStep(step0Measurements.getValue("frameDurationCpuMs"))}

    After
    ${renderStep(step3Measurements.getValue("frameDurationCpuMs"))}
    """.trimIndent()

    sendBenchmarkResult(benchmarkResult)
  }

  fun copyTestAssetToCache(assetName: String): File {
    val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    val outFile = File(ctx.cacheDir, assetName)
    val assetMgr = InstrumentationRegistry.getInstrumentation().context.assets
    assetMgr.open(assetName).use { input ->
      FileOutputStream(outFile).use { output ->
        input.copyTo(output)
      }
    }
    return outFile
  }

  @OptIn(ExperimentalMetricApi::class)
  private fun TraceProcessor.queryFrameMeasurements(traceFile: File): Map<String, Step> =
    loadTrace(PerfettoTrace(traceFile.absolutePath)) {
      val apiLevel = queryApiLevel()

      val metric = FrameTimingMetric()
      // Metric.getMeasurements is an internal API.
      @Suppress("INVISIBLE_REFERENCE")
      (metric.getMeasurements(
        captureInfo = Metric.CaptureInfo(
          apiLevel = apiLevel,
          targetPackageName = "com.compose.performance",
          testPackageName = "com.compose.performance.measure",
          startupMode = StartupMode.COLD
        ),
        traceSession = this
      ).associate({ it.name to Step(it) }))
    }

  private fun TraceProcessor.Session.queryApiLevel(): Int {
    return query(
      """
          SELECT int_value
          FROM metadata
          WHERE name = "android_sdk_version"
        """.trimIndent()
    )
      .first()
      .long("int_value")
      .toInt()
  }

  class Step(measurement: Metric.Measurement) {
    val data = measurement.data
    val sortedData = data.sorted()

    fun p(percentile: Int) = MetricResult.getPercentile(sortedData, percentile)
  }

  private fun sendBenchmarkResult(benchmarkResult: String) {
    val bundle = Bundle().apply {
      putString(
        "android.studio.v2display.benchmark",
        benchmarkResult
      )
    }
    InstrumentationRegistry.getInstrumentation().sendStatus(2, bundle)
  }
}