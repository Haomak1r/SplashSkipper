package com.example.splashskipper.data

/**
 * Pure Kotlin factory for [SkipRecord]. Record timestamps MUST come from the wall clock
 * (Unix epoch millis) because the UI formats them as dates; session timing (uptime) is separate.
 */
class RecordFactory(
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val idProvider: () -> Long
) {
    fun create(
        packageName: String,
        result: RecordResult,
        ruleId: String? = null,
        candidateType: String? = null,
        reasonCode: String? = null,
        region: String? = null,
        targetPackage: String? = null
    ): SkipRecord = SkipRecord(
        id = idProvider(),
        timestampMs = wallClock(),
        packageName = packageName,
        result = result,
        ruleId = ruleId,
        candidateType = candidateType,
        reasonCode = reasonCode,
        region = region,
        targetPackage = targetPackage
    )
}
