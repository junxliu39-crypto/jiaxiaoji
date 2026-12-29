package com.iwip.qingci.di

import com.iwip.qingci.core.voice.SystemVoiceEngine
import com.iwip.qingci.core.voice.VoiceEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** standard 风味：语音引擎绑定为系统 on-device 识别（方案 6.14.2）。 */
@Module
@InstallIn(SingletonComponent::class)
abstract class VoiceEngineModule {
    @Binds
    @Singleton
    abstract fun bindVoiceEngine(impl: SystemVoiceEngine): VoiceEngine
}
