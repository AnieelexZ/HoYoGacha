package com.hoyogacha.app

import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.remote.GachaApiClient
import com.hoyogacha.app.data.remote.GachaUrlParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class StabilityAndUxFixesTest {

    @Test
    fun readBoundedUtf8Text_readsValidJsonAndRejectsOversizedStream() {
        val small = """{"info":{"version":"v4.2"}}"""
        val ok = readBoundedUtf8Text(
            stream = ByteArrayInputStream(small.toByteArray(StandardCharsets.UTF_8)),
            maxBytes = 128
        )
        assertTrue(ok is BoundedReadResult.Success)
        assertEquals(small, (ok as BoundedReadResult.Success).text)

        val oversized = ByteArray(256) { 'a'.code.toByte() }
        val rejected = readBoundedUtf8Text(
            stream = ByteArrayInputStream(oversized),
            maxBytes = 128
        )
        assertEquals(BoundedReadResult.TooLarge, rejected)
    }

    @Test
    fun demoAccountDetection_onlyMatchesFixedDemoUidsWithPrefix() {
        val officialDemo = GachaAccountEntity(
            gameCode = "hk4e",
            uid = GachaAccountEntity.DEMO_GENSHIN_UID,
            nickname = "演示账号·旅行者"
        )
        assertTrue(officialDemo.isDemoAccount)

        val renamedRealAccount = GachaAccountEntity(
            gameCode = "hk4e",
            uid = "123456789",
            nickname = "演示账号·我的大号"
        )
        assertFalse(renamedRealAccount.isDemoAccount)

        val renamedDemoUidWithoutPrefix = GachaAccountEntity(
            gameCode = "hk4e",
            uid = GachaAccountEntity.DEMO_GENSHIN_UID,
            nickname = "普通备注"
        )
        assertFalse(renamedDemoUidWithoutPrefix.isDemoAccount)
    }

    @Test
    fun gachaApiClient_cancelsInFlightCallAndPropagatesCancellationException() = runBlocking {
        val requestStarted = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)

        val blockingClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                requestStarted.countDown()
                val call = chain.call()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (!call.isCanceled() && System.nanoTime() < deadline) {
                    Thread.sleep(10)
                }
                if (call.isCanceled()) {
                    callCancelled.countDown()
                    throw IOException("Canceled")
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"retcode":0,"message":"OK","data":{"list":[]}}""".toResponseBody())
                    .build()
            })
            .build()

        val apiClient = GachaApiClient(httpClient = blockingClient)
        val parsed = GachaUrlParser.parse(
            "https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog?authkey=abc123&game_biz=hk4e_cn"
        ).getOrThrow()

        val caughtCancellation = AtomicBoolean(false)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) {
            try {
                apiClient.fetchAllBanners(
                    parsedUrl = parsed,
                    fullSync = true,
                    existingIdsProvider = { _, _, _ -> emptySet() },
                    onProgress = {}
                )
            } catch (e: CancellationException) {
                caughtCancellation.set(true)
                throw e
            }
        }

        assertTrue("HTTP call should start", requestStarted.await(3, TimeUnit.SECONDS))
        job.cancel()
        job.join()

        assertTrue("Coroutine cancellation must propagate", caughtCancellation.get())
        assertTrue("In-flight OkHttp call must be cancelled", callCancelled.await(2, TimeUnit.SECONDS))
    }
}
