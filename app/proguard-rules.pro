# 青瓷记账 release 混淆规则
# Room / Hilt / kotlinx.serialization 的 keep 规则由各自依赖的 consumer 规则提供。
# M2 引入 @Serializable 备份模型后，如使用反射式序列化再在此补充 keep。

# 保留行号信息用于崩溃排查（release 映射文件需在发布时单独归档）
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# sherpa-onnx 2.0.1（仅 voice 风味打包）：JNI 通过类名 / 字段名（ptr 等）访问 Kotlin 包装类，
# 其 AAR 未附带 consumer 保留规则（proguard.txt 为空），release 混淆时必须整体保留，否则运行时 UnsatisfiedLinkError
-keep class com.k2fsa.sherpa.onnx.** { *; }
