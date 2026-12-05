package op.editor

import cx.m42.superizer.testing.AppContractTest
import cx.m42.superizer.testing.FakeAppRuntime
import openpost.data.MemorySessionStore
import openpost.data.MobileApi
import openpost.data.OpClient
import openpost.data.Session
import openpost.data.opHttpClient

/** Superizer's TCK: what a host assumes about the app and never checks again. No server: a session with no connections. */
class VideoEditorAppContractTest : AppContractTest(VideoEditorApp()) {
    override fun provideServices(runtime: FakeAppRuntime) {
        val http = opHttpClient()
        runtime.provide(OpClient.Key, OpClient(Session(MemorySessionStore(), MobileApi(http), "Test", "test"), http))
    }
}
