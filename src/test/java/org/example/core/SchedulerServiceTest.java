package org.example.core;

import org.example.model.QueryParams;
import org.example.storage.WriteMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class SchedulerServiceTest
{
  @TempDir
  Path tempDir;

  @Mock
  private AggregateService serviceMock;

  private SchedulerService schedulerService;

  @BeforeEach
  public void setUp()
  {
    when(this.serviceMock.aggregate(anyList(), anyMap())).thenReturn(Collections.emptyList());

    DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
    factory.registerSingleton("pool", new java.util.concurrent.ScheduledThreadPoolExecutor(1));

    this.schedulerService = new SchedulerService(this.serviceMock,
      factory.getBeanProvider(ScheduledThreadPoolExecutor.class));
  }

  @Test
  public void testStartAndStop()
  {
    helper();

    assertTrue(this.schedulerService.isRunning());

    this.schedulerService.stop();

    assertFalse(this.schedulerService.isRunning());
  }

  @Test
  public void testDoubleStart()
  {
    helper();

    assertThrows(IllegalStateException.class, this::helper);

    this.schedulerService.stop();
  }

  @Test
  public void testStopWithoutStart()
  {
    assertFalse(this.schedulerService.isRunning());

    assertDoesNotThrow(() -> this.schedulerService.stop());

    assertFalse(this.schedulerService.isRunning());
  }

  @Test
  public void testStartAndStopWithEmptyApis()
  {
    assertThrows(IllegalArgumentException.class, () -> this.schedulerService.start(
      Collections.emptyList(),
      Collections.emptyMap(),
      this.tempDir.resolve("empty_apis.json").toString(),
      WriteMode.APPEND,
      "json",
      1,
      1));

    assertFalse(this.schedulerService.isRunning());

    assertDoesNotThrow(() -> this.schedulerService.stop());

    assertFalse(this.schedulerService.isRunning());
  }

  @Test
  public void testThreadsActuallyRun() throws InterruptedException
  {
    CountDownLatch latch = new CountDownLatch(1);

    when(this.serviceMock.aggregate(anyList(), anyMap())).thenAnswer(invocation ->
    {
      latch.countDown();
      return Collections.emptyList();
    });

    String filePath = this.tempDir.resolve("latch_test.json").toString();

    this.schedulerService.start(
      List.of("weather"),
      Map.of("weather", List.of(new QueryParams())),
      filePath,
      WriteMode.APPEND,
      "json",
      1,
      10
    );

    boolean completed = latch.await(2, TimeUnit.SECONDS);

    assertTrue(completed, "Поток не запустился или не вызвал aggregate за 2 секунды");

    this.schedulerService.stop();
  }

  @Test
  void repeatsAfterCompletionAndLimitsConcurrency() throws Exception
  {
    CountDownLatch firstPair = new CountDownLatch(2);
    CountDownLatch release = new CountDownLatch(1);
    CountDownLatch repeated = new CountDownLatch(1);

    ConcurrentHashMap< String, Long > endTimes = new ConcurrentHashMap<>();

    AtomicInteger peak = new AtomicInteger();
    AtomicInteger active = new AtomicInteger();
    AtomicLong shortestGap = new AtomicLong(Long.MAX_VALUE);

    when(this.serviceMock.aggregate(anyList(), anyMap())).thenAnswer(call ->
    {
      Map< String, QueryParams > queries = call.getArgument(1);
      String id = queries.get("crypto").getParams().get("ids");
      peak.accumulateAndGet(active.incrementAndGet(), Math::max);

      try
      {
        Long previous = endTimes.get(id);
        if (previous != null)
        {
          shortestGap.accumulateAndGet(System.nanoTime() - previous, Math::min);
          repeated.countDown();
        }

        firstPair.countDown();
        release.await();

        return List.of();
      }
      finally
      {
        endTimes.put(id, System.nanoTime());
        active.decrementAndGet();
      }
    });

    List< QueryParams > queries = Stream.of("bitcoin", "ethereum", "litecoin")
      .map(id ->
      {
        QueryParams query = new QueryParams();
        query.add("ids", id);

        return query;
      })
      .toList();

    this.schedulerService.start(List.of("crypto"), Map.of("crypto", queries),
      this.tempDir.resolve("ticks.json").toString(), WriteMode.CREATE, "json", 2, 1);

    try
    {
      assertTrue(firstPair.await(3, TimeUnit.SECONDS));
      release.countDown();

      assertTrue(repeated.await(5, TimeUnit.SECONDS));
      assertEquals(2, peak.get());
      assertTrue(shortestGap.get() >= TimeUnit.SECONDS.toNanos(1));
    }
    finally
    {
      release.countDown();
      this.schedulerService.stop();
    }
  }

  private void helper()
  {
    String filePath = this.tempDir.resolve("scheduler_test.json").toString();

    this.schedulerService.start(
      List.of("weather"),
      Map.of("weather", List.of(new QueryParams())),
      filePath,
      WriteMode.APPEND,
      "json",
      1,
      1);
  }
}
