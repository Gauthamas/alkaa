package com.escodro.alkaa.galvanizer

import android.os.Build
import androidx.annotation.RequiresApi
import com.escodro.alarmapi.AlarmPermission
import com.escodro.domain.model.Task
import com.escodro.domain.usecase.task.AddTask
import com.escodro.permission.api.Permission
import com.escodro.permission.api.PermissionController
import `in`.gauthama.galvanizer.android.handlerSuspend
import `in`.gauthama.galvanizer.core.Registry
import `in`.gauthama.galvanizer.core.Values
import `in`.gauthama.galvanizer.core.fail
import `in`.gauthama.galvanizer.core.galvanizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.datetime.LocalDateTime

/**
 * The actions of the Galvanizer command bar on [com.escodro.alkaa.MainActivity].
 *
 * @param addTask the use case the Add button of the task sheet saves with
 * @param alarmPermission checked before a task with a due date, as the sheet does
 * @param permissionController checked before a task with a due date, as the sheet does
 * @param scope `null` in the app (the bar's own scope, `handlerSuspend { }`); a test scope when
 * the registry runs outside the Android bar, with the core `Executor`.
 */
@RequiresApi(Build.VERSION_CODES.O)
internal fun alkaaCommands(
    addTask: AddTask,
    alarmPermission: AlarmPermission,
    permissionController: PermissionController,
    scope: CoroutineScope? = null,
): Registry = galvanizer {
    action("add_task", "Add a task with a title and an optional due date and time") {
        val title = text("title", label = "task title", example = "buy milk")
        val due = dateTime("due", label = "due date and time", example = "tomorrow 6 pm")
            .optional()
        examples(
            "add a task buy milk",
            "add a task call the bank tomorrow at 6 pm",
            "add a task pay the rent friday 9 am",
        )
        confirm()
        val body: suspend (Values) -> Unit = { v ->
            addTaskCommand(
                title = v[title],
                due = v[due],
                addTask = addTask,
                alarmPermission = alarmPermission,
                permissionController = permissionController,
            )
        }
        if (scope == null) handlerSuspend(body) else handlerSuspend(scope, body)
    }
}

/**
 * What the Add button of the task sheet does (`AddTaskBottomSheetContent` ->
 * `AddTaskViewModel.addTask` -> [AddTask]), with the checks the sheet makes first.
 */
@RequiresApi(Build.VERSION_CODES.O)
internal suspend fun addTaskCommand(
    title: String,
    due: java.time.LocalDateTime?,
    addTask: AddTask,
    alarmPermission: AlarmPermission,
    permissionController: PermissionController,
) {
    // AddTaskViewModel.addTask returns without saving when the title is blank.
    if (title.isBlank()) fail("say what the task is, e.g. \"add a task buy milk\"")

    // DateTimerPicker keeps the date, hour and minute only (seconds are 0).
    val dueDate = due?.let { LocalDateTime(it.year, it.monthValue, it.dayOfMonth, it.hour, it.minute) }

    if (dueDate != null) {
        // OpenAlarmSchedulerImpl opens the date picker only when both permissions are granted.
        if (!alarmPermission.hasExactAlarmPermission()) {
            fail(
                "allow \"Alarms & reminders\" for Alkaa in the system settings, " +
                    "or add the task without a due date",
            )
        }
        if (!permissionController.isPermissionGranted(Permission.NOTIFICATION)) {
            fail("allow notifications for Alkaa, or add the task without a due date")
        }
    }

    // The Task AddTaskViewModel.addTask builds: no category from the bar, and
    // AlarmInterval.NEVER, which AlarmIntervalMapper.toDomain maps to null.
    addTask(
        Task(
            title = title,
            dueDate = dueDate,
            categoryId = null,
            alarmInterval = null,
        ),
    )
}
