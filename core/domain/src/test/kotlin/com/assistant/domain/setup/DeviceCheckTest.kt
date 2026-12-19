package com.assistant.domain.setup

import com.assistant.domain.model.CatalogArchive
import com.assistant.domain.model.CatalogFile
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.ModelRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCheckTest {

    private val mb = 1024L * 1024L
    private val gb = 1024L * mb

    private fun model(id: String, role: ModelRole, sizeMb: Long, minRamMb: Int, archive: Boolean = false) = CatalogModel(
        id = id, role = role, runtime = "r", displayName = id, license = "l", licenseUrl = "u",
        fileName = "$id.bin", sizeBytes = sizeMb * mb, sha256 = "s", downloadUrl = "http://x/$id",
        minRamMb = minRamMb,
        files = if (archive) listOf(CatalogFile("a.onnx", "", "s", sizeMb * mb)) else emptyList(),
        archive = if (archive) CatalogArchive("$id.tar.bz2", "http://x/$id.tar.bz2", "s", sizeMb * mb / 2) else null
    )

    private val chat = model("chat", ModelRole.CHAT, 2500, 3200)
    private val asr = model("asr", ModelRole.ASR, 160, 1024, archive = true)
    private val vad = model("vad", ModelRole.VAD, 1, 256)
    private val embed = model("embed", ModelRole.EMBEDDING, 35, 2000)
    private val aligner = model("aligner", ModelRole.ASR_ALIGNER, 50, 512)
    private val catalog = listOf(chat, asr, vad, embed, aligner)

    private fun check(
        installed: Set<ModelRole> = emptySet(), ramMb: Int = 6000, free: Long = 20 * gb, models: List<CatalogModel> = catalog
    ) = DeviceChecks.check(models, installed, ramMb, free)

    @Test
    fun aCapablePhoneWithRoomCanInstallTheWholeRecommendedSet() {
        val result = check()
        assertEquals(listOf("chat", "asr", "vad", "embed"), result.toInstall.map { it.id })
        assertTrue(result.canInstallAll)
        assertEquals(DeviceChecks.RECOMMENDED_ROLES.size, result.toInstall.size)
    }

    @Test
    fun theAlignerIsNotPartOfTheRecommendedSet() {
        assertFalse(check().toInstall.any { it.role == ModelRole.ASR_ALIGNER })
    }

    @Test
    fun anArchiveModelNeedsRoomForTheArchiveAndWhatIsExtractedFromIt() {
        assertEquals(asr.archive!!.sizeBytes + asr.sizeBytes, DeviceChecks.peakBytes(asr))
        assertEquals(chat.sizeBytes, DeviceChecks.peakBytes(chat))
    }

    @Test
    fun theSizeIsTheSumToDownloadAndAMarginIsKeptFree() {
        val result = check()
        assertEquals(result.toInstall.sumOf { DeviceChecks.peakBytes(it) }, result.downloadBytes)
        assertEquals(result.downloadBytes + DeviceChecks.FREE_SPACE_MARGIN_BYTES, result.neededFreeBytes)
    }

    @Test
    fun notEnoughStorageSaysHowMuchIsMissing() {
        val free = 2 * gb
        val result = check(free = free)
        assertFalse(result.canInstallAll)
        val issue = result.issues.filterIsInstance<SetupIssue.NotEnoughSpace>().single()
        assertEquals(free, issue.freeBytes)
        assertEquals(result.neededFreeBytes - free, issue.missingBytes)
        assertTrue(issue.missingBytes > 0)
    }

    @Test
    fun exactlyEnoughStorageIsEnough() {
        val need = check().neededFreeBytes
        assertTrue(check(free = need).canInstallAll)
        assertFalse(check(free = need - 1).canInstallAll)
    }

    @Test
    fun aPhoneTooSmallForTheChatModelLeavesItOutAndSaysSo() {
        val result = check(ramMb = 2500)
        assertFalse(result.toInstall.any { it.role == ModelRole.CHAT })
        val issue = result.issues.filterIsInstance<SetupIssue.CannotRun>().single()
        assertEquals(chat, issue.model)
        assertEquals(2500, issue.deviceRamMb)
        // What the phone can still do: record, measure and transcribe, but not give AI feedback.
        assertTrue(Capability.AI_FEEDBACK !in result.worksAfterInstall)
        assertTrue(Capability.TRANSCRIPT in result.worksAfterInstall)
        assertTrue(Capability.RECORD_AND_MEASURE in result.worksAfterInstall)
    }

    @Test
    fun theSpaceCheckCountsOnlyWhatWillBeInstalled() {
        val withChat = check(free = 2 * gb)
        val withoutChat = check(ramMb = 2500, free = 2 * gb)
        assertTrue(withChat.issues.any { it is SetupIssue.NotEnoughSpace })
        assertFalse(withoutChat.issues.any { it is SetupIssue.NotEnoughSpace })
    }

    @Test
    fun whatIsInstalledIsNotDownloadedAgainAndStillWorks() {
        val result = check(installed = setOf(ModelRole.CHAT, ModelRole.VAD), free = 1 * gb)
        assertEquals(listOf("asr", "embed"), result.toInstall.map { it.id })
        assertTrue(Capability.AI_FEEDBACK in result.worksNow)
        assertTrue(Capability.TRANSCRIPT !in result.worksNow)
        assertTrue(Capability.TRANSCRIPT in result.worksAfterInstall)
    }

    @Test
    fun theFallbackChatModelCountsAsChat() {
        val result = check(installed = setOf(ModelRole.CHAT_FALLBACK))
        assertFalse(result.toInstall.any { it.role == ModelRole.CHAT })
        assertTrue(Capability.AI_FEEDBACK in result.worksNow)
    }

    @Test
    fun nothingToInstallNeedsNoSpaceAndIsComplete() {
        val result = check(installed = DeviceChecks.RECOMMENDED_ROLES.toSet(), free = 0L)
        assertTrue(result.toInstall.isEmpty())
        assertEquals(0L, result.neededFreeBytes)
        assertTrue(result.canInstallAll)
        assertTrue(result.isComplete)
    }

    @Test
    fun withNothingInstalledOnlyRecordingAndMeasuringWork() {
        assertEquals(setOf(Capability.RECORD_AND_MEASURE), check().worksNow)
    }

    @Test
    fun aRoleMissingFromTheCatalogIsSkippedWithoutAnIssue() {
        val result = check(models = listOf(chat, asr, vad))
        assertEquals(listOf("chat", "asr", "vad"), result.toInstall.map { it.id })
        assertTrue(result.canInstallAll)
    }

    @Test
    fun aSecondCatalogModelOfARoleIsUsedWhenTheFirstIsTooBig() {
        val small = model("chat-small", ModelRole.CHAT, 800, 1500)
        val result = check(ramMb = 2000, models = listOf(chat, small, asr, vad, embed))
        assertEquals("chat-small", result.toInstall.first().id)
        assertTrue(result.issues.none { it is SetupIssue.CannotRun })
    }
}
