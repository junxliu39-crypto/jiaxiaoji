package com.iwip.qingci.di

import com.iwip.qingci.core.voice.SherpaVoiceEngine
import com.iwip.qingci.core.voice.VoiceEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** voice 风味：语音引擎绑定为 sherpa-onnx 内置离线模型（方案 6.14.2）。 */
@Module
@InstallIn(SingletonComponent::class)
abstract class VoiceEngineModule {
    @Binds
    @Singleton
    abstract fun bindVoiceEngine(impl: SherpaVoiceEngine): VoiceEngine
}
