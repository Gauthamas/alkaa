package com.escodro.alkaa.galvanizer

import com.escodro.alarmapi.AlarmPermission
import com.escodro.domain.model.Task
import com.escodro.domain.usecase.task.AddTask
import com.escodro.permission.api.Permission
import com.escodro.permission.api.PermissionController
import `in`.gauthama.galvanizer.core.ActionFailure
import `in`.gauthama.galvanizer.core.ActionSpec
import `in`.gauthama.galvanizer.core.ExecResult
import `in`.gauthama.galvanizer.core.Executor
import `in`.gauthama.galvanizer.core.Galvanizer
import `in`.gauthama.galvanizer.core.MapResult
import `in`.gauthama.galvanizer.core.Mapper
import `in`.gauthama.galvanizer.core.Severity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The add_task action with the core Executor and a scripted Mapper: no device, no model. */
internal class AddTaskCommandTest {

    private val addTask = RecordingAddTask()
    private val alarmPermission = FakeAlarmPermission()
    private val permissions = FakePermissionController()

    private val registry = alkaaCommands(
        addTask = addTask,
        alarmPermission = alarmPermission,
        permissionController = permissions,
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    @Test
    fun check_has_no_error_and_no_warning() {
        // The registry the app attaches (no scope), as the Android bar checks it.
        val appRegistry = alkaaCommands(addTask, alarmPermission, permissions)
        val findings = Galvanizer.checkAll(appRegistry, mainThreadHandlers = true)
        findings.forEach { println("${it.severity} ${it.action}: ${it.message}") }
        assertEquals(
            emptyList<String>(),
            findings.filter { it.severity != Severity.NOTE }.map { it.message },
        )
    }

    @Test
    fun add_task_asks_for_confirmation_first() {
        val result = Executor(registry).execute(call("title" to "buy milk"), "main")

        assertEquals(ExecResult.NeedsConfirm, result)
        assertEquals(emptyList<Task>(), addTask.added)
    }

    @Test
    fun add_task_with_title_saves_what_the_add_button_saves() {
        val result = run(call("title" to "buy milk"))

        assertTrue(result.toString(), result is ExecResult.Done)
        // AddTaskViewModel.addTask(title, categoryId = null, dueDate = null, NEVER)
        assertEquals(listOf(Task(title = "buy milk")), addTask.added)
    }

    @Test
    fun add_task_with_due_date_saves_the_date_and_time() {
        val result = run(call("title" to "call the bank", "due" to "2026-12-13T18:00"))

        assertTrue(result.toString(), result is ExecResult.Done)
        val expected = Task(
            title = "call the bank",
            dueDate = LocalDateTime(2026, 12, 13, 18, 0),
            categoryId = null,
            alarmInterval = null,
        )
        assertEquals(listOf(expected), addTask.added)
    }

    @Test
    fun add_task_with_due_date_fails_without_the_exact_alarm_permission() {
        alarmPermission.granted = false

        val result = run(call("title" to "call the bank", "due" to "2026-12-13T18:00"))

        assertFailedWith(result, "Alarms & reminders")
        assertEquals(emptyList<Task>(), addTask.added)
    }

    @Test
    fun add_task_with_due_date_fails_without_the_notification_permission() {
        permissions.notificationGranted = false

        val result = run(call("title" to "call the bank", "due" to "2026-12-13T18:00"))

        assertFailedWith(result, "allow notifications")
        assertEquals(emptyList<Task>(), addTask.added)
    }

    @Test
    fun add_task_without_due_date_needs_no_permission() {
        // The sheet checks the permissions only when the alarm row is tapped.
        alarmPermission.granted = false
        permissions.notificationGranted = false

        val result = run(call("title" to "buy milk"))

        assertTrue(result.toString(), result is ExecResult.Done)
        assertEquals(listOf(Task(title = "buy milk")), addTask.added)
    }

    @Test
    fun add_task_with_blank_title_fails() {
        val result = run(call("title" to "   "))

        assertFailedWith(result, "say what the task is")
        assertEquals(emptyList<Task>(), addTask.added)
    }

    @Test
    fun sentences_become_add_task_calls() {
        val mapper = Scripted(
            mapOf(
                "add a task buy milk" to call("title" to "buy milk"),
                "add a task call the bank tomorrow at 6 pm" to
                    call("title" to "call the bank", "due" to "tomorrow 6 pm"),
            ),
        )
        val galvanizer = Galvanizer(
            registry,
            mapper,
            now = { LocalTime.of(9, 0) },
            today = { LocalDate.of(2026, 12, 12) },
        )

        assertEquals(call("title" to "buy milk"), galvanizer.propose("add a task buy milk", "main"))
        val withDate = galvanizer.propose("add a task call the bank tomorrow at 6 pm", "main")
        assertEquals(call("title" to "call the bank", "due" to "2026-12-13T18:00"), withDate)

        assertTrue(run(withDate as MapResult.Call) is ExecResult.Done)
        assertEquals(LocalDateTime(2026, 12, 13, 18, 0), addTask.added.single().dueDate)
    }

    private fun call(vararg values: Pair<String, String>) =
        MapResult.Call("add_task", mapOf(*values))

    private fun run(call: MapResult.Call): ExecResult {
        val done = CountDownLatch(1)
        var result: ExecResult? = null
        Executor(registry).execute(call, "main", confirmed = true) {
            result = it
            done.countDown()
        }
        assertTrue("the handler did not finish", done.await(5, TimeUnit.SECONDS))
        return result!!
    }

    private fun assertFailedWith(result: ExecResult, text: String) {
        assertTrue(result.toString(), result is ExecResult.Failed)
        val error = (result as ExecResult.Failed).error
        assertTrue(error.toString(), error is ActionFailure)
        assertTrue(error.message, error.message!!.contains(text))
    }

    private class Scripted(private val answers: Map<String, MapResult>) : Mapper {
        override fun map(sentence: String, actions: List<ActionSpec>, today: LocalDate) =
            answers[sentence] ?: MapResult.None
    }

    private class RecordingAddTask : AddTask {
        val added = mutableListOf<Task>()
        override suspend fun invoke(task: Task) {
            added += task
        }
    }

    private class FakeAlarmPermission : AlarmPermission {
        var granted = true
        override fun hasExactAlarmPermission(): Boolean = granted
        override fun openExactAlarmPermissionScreen() = Unit
        override fun openAppSettings() = Unit
    }

    private class FakePermissionController : PermissionController {
        var notificationGranted = true
        override val controller: Any = Unit
        override suspend fun requestPermission(permission: Permission) = Unit
        override suspend fun isPermissionGranted(permission: Permission): Boolean =
            notificationGranted
    }
}
