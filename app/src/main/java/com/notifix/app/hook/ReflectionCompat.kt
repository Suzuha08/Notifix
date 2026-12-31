package com.notifix.app.hook

import android.service.notification.StatusBarNotification
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Field
import java.lang.reflect.Method

internal object ReflectionCompat {

    fun findFirstClass(classLoader: ClassLoader, vararg classNames: String): Class<*>? {
        for (name in classNames) {
            val clazz = XposedHelpers.findClassIfExists(name, classLoader)
            if (clazz != null) return clazz
        }
        return null
    }

    fun findFieldRecursive(clazz: Class<*>, fieldName: String): Field? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            try {
                val field = current.getDeclaredField(fieldName)
                field.isAccessible = true
                return field
            } catch (_: NoSuchFieldException) {
                // continue searching superclasses
            }
            current = current.superclass
        }
        return null
    }

    fun getFieldValue(target: Any?, fieldName: String): Any? {
        if (target == null) return null
        val field = findFieldRecursive(target.javaClass, fieldName) ?: return null
        return runCatching { field.get(target) }.getOrNull()
    }

    fun setFieldValue(target: Any?, fieldName: String, value: Any?): Boolean {
        if (target == null) return false
        val field = findFieldRecursive(target.javaClass, fieldName) ?: return false
        return runCatching {
            field.set(target, value)
            true
        }.getOrDefault(false)
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> getFieldValueByType(target: Any?, fieldType: Class<T>): T? {
        if (target == null) return null
        var current: Class<*>? = target.javaClass
        while (current != null && current != Any::class.java) {
            for (field in current.declaredFields) {
                if (fieldType.isAssignableFrom(field.type)) {
                    field.isAccessible = true
                    val value = runCatching { field.get(target) }.getOrNull()
                    if (value != null && fieldType.isInstance(value)) {
                        return value as T
                    }
                }
            }
            current = current.superclass
        }
        return null
    }

    fun findMethodsByName(clazz: Class<*>, methodName: String): List<Method> {
        val result = mutableListOf<Method>()
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            for (method in current.declaredMethods) {
                if (method.name == methodName) {
                    method.isAccessible = true
                    result += method
                }
            }
            current = current.superclass
        }
        return result
    }

    fun invokeZeroArg(target: Any?, methodName: String): Any? {
        if (target == null) return null
        return runCatching {
            XposedHelpers.callMethod(target, methodName)
        }.getOrNull()
    }

    fun extractSbnFromNotificationEntry(entry: Any?): StatusBarNotification? {
        if (entry == null) return null
        if (entry is StatusBarNotification) return entry
        (invokeZeroArg(entry, "getSbn") as? StatusBarNotification)?.let { return it }
        (getFieldValue(entry, "mSbn") as? StatusBarNotification)?.let { return it }
        return getFieldValueByType(entry, StatusBarNotification::class.java)
    }
}
