package app.focusproject.data

/**
 * Decides which tasks are locked by their dependencies. Pure, so the Plan screen, widgets
 * and the AI API all agree on the same answer.
 *
 * A task is locked while any of its dependencies is unmet. A dependency on a task that was
 * deleted counts as met, so a deletion can never lock a task for ever.
 */
object Unlocks {
    data class Lock(val taskId: String, val waitingOn: List<TaskDependency>)

    fun isMet(dep: TaskDependency, tasks: Map<String, TaskItem>, times: Map<String, TaskTime>): Boolean {
        val other = tasks[dep.dependsOnTaskId] ?: return true
        if (other.deletedAt != null) return true
        return when (dep.criteria) {
            DependencyCriteria.COMPLETED -> other.status == TaskStatus.DONE
            DependencyCriteria.STARTED -> other.status != TaskStatus.TODO || (times[other.id]?.sessions ?: 0) > 0
            DependencyCriteria.TIME_SPENT -> (times[other.id]?.focusMs ?: 0) >= (dep.minutes ?: 0) * 60_000L
            else -> true
        }
    }

    /** Locked tasks with the dependencies they are still waiting on. Done tasks are never locked. */
    fun locks(tasks: Collection<TaskItem>, deps: List<TaskDependency>, times: Map<String, TaskTime>): Map<String, Lock> {
        val byId = tasks.associateBy { it.id }
        return deps.filter { it.deletedAt == null }.groupBy { it.taskId }.mapNotNull { (taskId, list) ->
            val t = byId[taskId] ?: return@mapNotNull null
            if (t.status == TaskStatus.DONE) return@mapNotNull null
            val waiting = list.filterNot { isMet(it, byId, times) }
            if (waiting.isEmpty()) null else taskId to Lock(taskId, waiting)
        }.toMap()
    }

    /** True if making [taskId] depend on [dependsOn] would create a cycle. */
    fun wouldCycle(taskId: String, dependsOn: String, deps: List<TaskDependency>): Boolean {
        if (taskId == dependsOn) return true
        val edges = deps.filter { it.deletedAt == null }.groupBy({ it.taskId }, { it.dependsOnTaskId })
        val seen = HashSet<String>()
        val stack = ArrayDeque(listOf(dependsOn))
        while (stack.isNotEmpty()) {
            val x = stack.removeLast()
            if (x == taskId) return true
            if (seen.add(x)) edges[x]?.let { stack.addAll(it) }
        }
        return false
    }

    /**
     * The step of each task in the plan: 0 for tasks that wait on nothing, otherwise one more than
     * the latest task it waits on. Dependencies on tasks outside [tasks] are ignored.
     */
    fun steps(tasks: Collection<TaskItem>, deps: List<TaskDependency>): Map<String, Int> {
        val ids = tasks.map { it.id }.toSet()
        val waits = deps.filter { it.deletedAt == null && it.taskId in ids && it.dependsOnTaskId in ids }.groupBy({ it.taskId }, { it.dependsOnTaskId })
        val memo = HashMap<String, Int>()
        fun step(id: String, seen: Set<String>): Int = memo[id] ?: run {
            val before = waits[id].orEmpty().filter { it !in seen }
            (if (before.isEmpty()) 0 else 1 + before.maxOf { step(it, seen + id) }).also { memo[id] = it }
        }
        return ids.associateWith { step(it, emptySet()) }
    }
}


/**
 * Phase dependencies: a phase stays locked until every phase in its `unlockAfter` list is done.
 * A prerequisite that was deleted counts as done.
 */
object PhaseUnlocks {
    fun prereqs(p: Phase): List<String> = p.unlockAfter.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != p.id }

    /** Prerequisites of [p] that are not done yet. */
    fun waitingOn(p: Phase, phases: Collection<Phase>): List<Phase> {
        val byId = phases.associateBy { it.id }
        return prereqs(p).mapNotNull { byId[it] }.filter { it.deletedAt == null && it.status != PhaseStatus.DONE }
    }

    fun isLocked(p: Phase, phases: Collection<Phase>) = p.status != PhaseStatus.DONE && waitingOn(p, phases).isNotEmpty()

    /** Phases that open now that [done] is finished: planned phases whose last prerequisite it was. */
    fun openedBy(done: Phase, phases: Collection<Phase>): List<Phase> {
        val after = phases.map { if (it.id == done.id) it.copy(status = PhaseStatus.DONE) else it }
        return after.filter { it.deletedAt == null && it.status == PhaseStatus.PLANNED && done.id in prereqs(it) && waitingOn(it, after).isEmpty() }
    }

    /** True if [phaseId] opening after [after] would make phases wait on each other in a loop. */
    fun wouldCycle(phaseId: String, after: Collection<String>, phases: Collection<Phase>): Boolean {
        val edges = phases.associate { it.id to prereqs(it) }.toMutableMap()
        edges[phaseId] = after.toList()
        val seen = HashSet<String>()
        val stack = ArrayDeque(after.toList())
        while (stack.isNotEmpty()) {
            val x = stack.removeLast()
            if (x == phaseId) return true
            if (seen.add(x)) edges[x]?.let { stack.addAll(it) }
        }
        return false
    }
}
