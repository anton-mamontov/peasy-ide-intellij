package io.github.antonmamontov.peasy.run

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project

object PNotifications {
    private const val GROUP = "Peasy"

    fun notify(project: Project, text: String, type: NotificationType) {
        NotificationGroupManager.getInstance().getNotificationGroup(GROUP).createNotification(text, type).notify(project)
    }
}
