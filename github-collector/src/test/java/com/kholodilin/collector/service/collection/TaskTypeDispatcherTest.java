package com.kholodilin.collector.service.collection;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class TaskTypeDispatcherTest {
  @Test
  void rejectsDuplicateRegistration() {
    TaskTypeDispatcher dispatcher =
        new TaskTypeDispatcher().put(TaskType.STATS, (context, origin, job, draft) -> {});
    assertThatThrownBy(() -> dispatcher.put(TaskType.STATS, (context, origin, job, draft) -> {}))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Duplicate handler")
        .hasMessageContaining("STATS");
  }

  @Test
  void requireCompleteRejectsMissingTaskTypes() {
    TaskTypeDispatcher incomplete =
        new TaskTypeDispatcher().put(TaskType.STATS, (context, origin, job, draft) -> {});
    assertThatThrownBy(incomplete::requireComplete)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Missing handler");
  }

  @Test
  void requireCompleteAcceptsFullCoverageAndRoutesByType() {
    EnumSet<TaskType> registered = EnumSet.noneOf(TaskType.class);
    AtomicReference<TaskType> routed = new AtomicReference<>();
    TaskTypeDispatcher dispatcher = new TaskTypeDispatcher();
    for (TaskType type : TaskType.values()) {
      dispatcher.put(
          type,
          (context, origin, job, draft) -> {
            registered.add(type);
            routed.set(job.type());
          });
    }
    dispatcher.requireComplete();

    JobRequest job = job(TaskType.TOPIC_WATCH);
    dispatcher.dispatch(new CollectionContext("rgm", 1L), "rgm", job, new CollectionDraft());

    assertThat(routed.get()).isEqualTo(TaskType.TOPIC_WATCH);
    assertThat(registered).containsExactly(TaskType.TOPIC_WATCH);
  }

  @Test
  void dispatchFailsClosedForUnregisteredType() {
    List<TaskType> called = new ArrayList<>();
    TaskTypeDispatcher dispatcher =
        new TaskTypeDispatcher()
            .put(TaskType.STATS, (context, origin, job, draft) -> called.add(TaskType.STATS));
    assertThatThrownBy(() ->
            dispatcher.dispatch(
                new CollectionContext("rgm", 1L),
                "rgm",
                job(TaskType.TRAFFIC),
                new CollectionDraft()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unsupported task type")
        .hasMessageContaining("TRAFFIC");
    assertThat(called).isEmpty();
  }

  @Test
  void springCollaboratorRegistrationDoesNotDependOnAssignedTaskCollectionService()
      throws Exception {
    var ctor =
        TaskTypeDispatcher.class.getDeclaredConstructor(
            StatsTaskCollector.class,
            GrowthEventsTaskCollector.class,
            DiscoveryTaskCollector.class,
            AccessCheckCollector.class,
            TrafficTaskCollector.class,
            LanguagesTaskCollector.class,
            PopularSourcesTaskCollector.class,
            SearchTaskCollector.class);
    assertThat(ctor.getParameterTypes()).doesNotContain(AssignedTaskCollectionService.class);
  }

  private static JobRequest job(TaskType type) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.of(2026, 1, 1),
        1,
        type == TaskType.TOPIC_WATCH
            ? new Parameters(null, "java", null, 10, null, null)
            : Parameters.repository(),
        "rgm-results",
        Instant.parse("2026-01-01T01:00:00Z"));
  }
}
