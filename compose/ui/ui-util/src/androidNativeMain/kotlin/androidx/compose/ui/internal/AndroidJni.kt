/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package androidx.compose.ui.internal

import androidx.compose.ui.InternalComposeUiApi
import kotlin.concurrent.Volatile
import kotlinx.cinterop.*
import platform.android.*

/**
 * Access to Android framework services from Kotlin/Native. Only the VM and Application are
 * process-wide. Environments are thread-specific and every local reference is scoped to [withEnv].
 */
@InternalComposeUiApi
class AndroidJni private constructor(private val env: CPointer<JNIEnvVar>) {
    private val jni = checkNotNull(env.pointed.value).pointed

    companion object {
        @Volatile private var vm: CPointer<JavaVMVar>? = null
        private val registeredServices = mutableSetOf<String>()

        // An Application lives as long as its VM. Never hold an Activity or its env between calls.
        @Volatile private var applicationRef: jobject? = null
        @Volatile
        var sdkVersion: Int = 0
            private set

        fun install(activity: CPointer<ANativeActivity>) {
            vm = checkNotNull(activity.pointed.vm)
            sdkVersion = activity.pointed.sdkVersion
            if (applicationRef == null) {
                applicationRef = withEnv {
                    val context =
                        call(
                                activity.pointed.clazz,
                                "getApplicationContext",
                                "()Landroid/content/Context;",
                            )
                            .required()
                    checked(jni.NewGlobalRef!!(env, context))
                }
            }
        }

        /** Returns null outside an Android process, or if a framework call raises an exception. */
        fun <T> withEnv(block: AndroidJni.() -> T): T? = memScoped {
            val vm = vm ?: return null
            val invoker = checkNotNull(vm.pointed.value).pointed
            val ptr = alloc<CPointerVar<JNIEnvVar>>()
            val status = invoker.GetEnv!!(vm, ptr.ptr.reinterpret(), JNI_VERSION_1_6)
            when (status) {
                JNI_OK -> Unit
                JNI_EDETACHED ->
                    if (invoker.AttachCurrentThread!!(vm, ptr.ptr, null) != JNI_OK) return null
                else -> return null
            }
            try {
                val env = checkNotNull(ptr.value)
                val scope = AndroidJni(env)
                if (scope.jni.PushLocalFrame!!(env, 64) != JNI_OK) {
                    scope.jni.ExceptionClear!!(env)
                    return null
                }
                try {
                    scope.block()
                } catch (_: FrameworkException) {
                    null
                } finally {
                    scope.jni.PopLocalFrame!!(env, null)
                }
            } finally {
                if (status == JNI_EDETACHED) invoker.DetachCurrentThread!!(vm)
            }
        }
    }

    val application: jobject
        get() = applicationRef.required()

    /** The owner of a long-lived Java object must call [release] when detached. */
    fun retain(value: jobject): jobject = checked(jni.NewGlobalRef!!(env, value)).required()

    fun release(value: jobject) {
        jni.DeleteGlobalRef!!(env, value)
    }

    /** The returned manager belongs to the local Java AssetManager in this JNI frame. */
    fun assets(): CPointer<cnames.structs.AAssetManager> {
        val assets =
            call(application, "getAssets", "()Landroid/content/res/AssetManager;").required()
        return checked(AAssetManager_fromJava(env, assets)).required()
    }

    private class FrameworkException : RuntimeException()

    private fun <T> checked(result: T): T {
        if (jni.ExceptionCheck!!(env).toInt() != 0) {
            jni.ExceptionClear!!(env)
            throw FrameworkException()
        }
        return result
    }

    private fun <T : Any> T?.required(): T = this ?: throw FrameworkException()

    private fun findClass(name: String): jclass = memScoped {
        checked(jni.FindClass!!(env, name.cstr.ptr)).required()
    }

    private fun method(type: jclass, name: String, signature: String): jmethodID = memScoped {
        checked(jni.GetMethodID!!(env, type, name.cstr.ptr, signature.cstr.ptr)).required()
    }

    private fun methodOf(receiver: jobject?, name: String, signature: String): jmethodID {
        val type = checked(jni.GetObjectClass!!(env, receiver.required())).required()
        return try {
            method(type, name, signature)
        } finally {
            jni.DeleteLocalRef!!(env, type)
        }
    }

    private fun MemScope.arguments(values: Array<out Any?>): CPointer<jvalue>? {
        if (values.isEmpty()) return null
        val args = allocArray<jvalue>(values.size)
        values.forEachIndexed { index, value ->
            when (value) {
                null -> args[index].l = null
                is CPointer<*> -> args[index].l = value
                is String -> args[index].l = javaString(value)
                is Int -> args[index].i = value
                is Float -> args[index].f = value
                is Long -> args[index].j = value
                is Boolean -> args[index].z = if (value) 1u else 0u
                else -> error("Unsupported JNI argument type ${value::class}")
            }
        }
        return args
    }

    // Use UTF-16 directly. JNI modified UTF-8 cannot round-trip NULs and supplementary characters
    // via Kotlin/Native's standard UTF-8 helpers.
    fun javaString(value: String): jstring = memScoped {
        checked(jni.NewString!!(env, value.wcstr.ptr, value.length)).required()
    }

    fun string(value: jstring?): String? {
        if (value == null) return null
        val size = checked(jni.GetStringLength!!(env, value))
        if (size == 0) return ""
        val chars = CharArray(size)
        chars.usePinned {
            checked(jni.GetStringRegion!!(env, value, 0, size, it.addressOf(0).reinterpret()))
        }
        return chars.concatToString()
    }

    fun intArray(values: IntArray): jintArray {
        val array = checked(jni.NewIntArray!!(env, values.size)).required()
        if (values.isNotEmpty())
            values.usePinned {
                checked(jni.SetIntArrayRegion!!(env, array, 0, values.size, it.addressOf(0)))
            }
        return array
    }

    fun stringArray(values: List<String>): jobjectArray {
        val array =
            checked(jni.NewObjectArray!!(env, values.size, findClass("java/lang/String"), null))
                .required()
        values.forEachIndexed { index, value ->
            checked(jni.SetObjectArrayElement!!(env, array, index, javaString(value)))
        }
        return array
    }

    fun construct(type: String, signature: String, vararg args: Any?): jobject =
        construct(findClass(type), signature, *args)

    private fun construct(type: jclass, signature: String, vararg args: Any?): jobject = memScoped {
        val id = method(type, "<init>", signature)
        checked(jni.NewObjectA!!(env, type, id, arguments(args))).required()
    }

    class NativeMethod(val name: String, val signature: String, val function: COpaquePointer)

    /**
     * Create an optional callback adapter on the UI thread. NativeActivity loads the app's library
     * through the framework, so FindClass alone cannot resolve application classes. Missing
     * adapters fall back to the host's built-in services.
     */
    fun createService(
        name: String,
        context: jobject?,
        token: Long,
        vararg methods: NativeMethod,
    ): jobject? =
        try {
            val loader = call(application, "getClassLoader", "()Ljava/lang/ClassLoader;")
            val type =
                call(
                        loader,
                        "loadClass",
                        "(Ljava/lang/String;)Ljava/lang/Class;",
                        "org.jetbrains.compose.androidnative.$name",
                    )
                    .required()
            if (name !in registeredServices) {
                memScoped {
                    val entries = allocArray<JNINativeMethod>(methods.size)
                    methods.forEachIndexed { index, method ->
                        entries[index].name = method.name.cstr.ptr
                        entries[index].signature = method.signature.cstr.ptr
                        entries[index].fnPtr = method.function
                    }
                    if (
                        checked(jni.RegisterNatives!!(env, type, entries, methods.size)) != JNI_OK
                    ) {
                        throw FrameworkException()
                    }
                }
                registeredServices += name
            }
            construct(type, "(Landroid/content/Context;J)V", context, token)
        } catch (_: FrameworkException) {
            null
        }

    fun static(type: String, name: String, signature: String, vararg args: Any?): jobject? =
        memScoped {
            val cls = findClass(type)
            val id =
                checked(jni.GetStaticMethodID!!(env, cls, name.cstr.ptr, signature.cstr.ptr))
                    .required()
            checked(jni.CallStaticObjectMethodA!!(env, cls, id, arguments(args)))
        }

    fun staticInt(type: String, name: String, signature: String, vararg args: Any?): Int =
        memScoped {
            val cls = findClass(type)
            val id =
                checked(jni.GetStaticMethodID!!(env, cls, name.cstr.ptr, signature.cstr.ptr))
                    .required()
            checked(jni.CallStaticIntMethodA!!(env, cls, id, arguments(args)))
        }

    fun staticBoolean(type: String, name: String, signature: String, vararg args: Any?): Boolean =
        memScoped {
            val cls = findClass(type)
            val id =
                checked(jni.GetStaticMethodID!!(env, cls, name.cstr.ptr, signature.cstr.ptr))
                    .required()
            checked(jni.CallStaticBooleanMethodA!!(env, cls, id, arguments(args))).toInt() != 0
        }

    fun call(receiver: jobject?, name: String, signature: String, vararg args: Any?): jobject? =
        memScoped {
            val id = methodOf(receiver, name, signature)
            checked(jni.CallObjectMethodA!!(env, receiver, id, arguments(args)))
        }

    fun text(receiver: jobject?, name: String): String? =
        string(call(receiver, name, "()Ljava/lang/String;"))

    fun int(receiver: jobject?, name: String, signature: String = "()I", vararg args: Any?): Int =
        memScoped {
            val id = methodOf(receiver, name, signature)
            checked(jni.CallIntMethodA!!(env, receiver, id, arguments(args)))
        }

    fun float(receiver: jobject?, name: String): Float =
        checked(jni.CallFloatMethodA!!(env, receiver, methodOf(receiver, name, "()F"), null))

    fun long(receiver: jobject?, name: String): Long =
        checked(jni.CallLongMethodA!!(env, receiver, methodOf(receiver, name, "()J"), null))

    fun boolean(
        receiver: jobject?,
        name: String,
        signature: String = "()Z",
        vararg args: Any?,
    ): Boolean = memScoped {
        val id = methodOf(receiver, name, signature)
        checked(jni.CallBooleanMethodA!!(env, receiver, id, arguments(args))).toInt() != 0
    }

    fun void(receiver: jobject?, name: String, signature: String, vararg args: Any?) = memScoped {
        val id = methodOf(receiver, name, signature)
        checked(jni.CallVoidMethodA!!(env, receiver, id, arguments(args)))
    }

    fun intField(receiver: jobject?, name: String): Int = memScoped {
        val type = checked(jni.GetObjectClass!!(env, receiver.required())).required()
        val id = checked(jni.GetFieldID!!(env, type, name.cstr.ptr, "I".cstr.ptr)).required()
        checked(jni.GetIntField!!(env, receiver, id))
    }

    fun floatField(receiver: jobject?, name: String): Float = memScoped {
        val type = checked(jni.GetObjectClass!!(env, receiver.required())).required()
        val id = checked(jni.GetFieldID!!(env, type, name.cstr.ptr, "F".cstr.ptr)).required()
        checked(jni.GetFloatField!!(env, receiver, id))
    }

    fun locale(tag: String): jobject? =
        static("java/util/Locale", "forLanguageTag", "(Ljava/lang/String;)Ljava/util/Locale;", tag)
}
