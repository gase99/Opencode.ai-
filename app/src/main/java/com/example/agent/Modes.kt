package com.example.agent

import com.example.utils.AgentPermissionException

/**
 * کنترل‌کننده دسترسی برای حالت‌های Plan و Build.
 * در حالت Plan هرگونه نوشتن یا اجرای دستور Shell مسدود می‌شود.
 */
class AccessController(val mode: AgentMode) {

    fun canRead(): Boolean = true

    fun canWrite(): Boolean = mode == AgentMode.BUILD

    fun canExecuteShell(): Boolean = mode == AgentMode.BUILD

    fun requireWrite(actionDescriptionFa: String) {
        if (!canWrite()) {
            throw AgentPermissionException(
                "عملیات «$actionDescriptionFa» در حالت Plan (فقط خواندن) مسدود است. برای اعمال تغییرات به حالت Build تغییر وضعیت دهید.",
            )
        }
    }

    fun requireExecuteShell(command: String) {
        if (!canExecuteShell()) {
            throw AgentPermissionException(
                "اجرای دستور «$command» در حالت Plan (فقط خواندن) مجاز نیست. ابتدا حالت عامل را روی Build قرار دهید.",
            )
        }
    }
}
