package org.example.core;

import jakarta.annotation.PreDestroy;
import org.example.exception.StorageException;
import org.example.model.AggregatedRecord;
import org.example.model.QueryParams;
import org.example.storage.Storage;
import org.example.storage.StorageFactory;
import org.example.storage.WriteMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import org.springframework.beans.factory.ObjectProvider;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class SchedulerService
{
  private static final Logger log = LoggerFactory.getLogger(SchedulerService.class);
  private final AggregateService aggregateService;

  private final ObjectProvider< ScheduledThreadPoolExecutor > pools;
  private ScheduledThreadPoolExecutor scheduledExecutor;
  private List< String > activeApis = List.of();
  private int concurrency;
  private int delay;
  private Storage lastStorage;
  private String lastFile;
  private String lastFormat;

  private final AtomicBoolean isRunning = new AtomicBoolean(false);

  @Autowired
  public SchedulerService(AggregateService aggregateService, ObjectProvider< ScheduledThreadPoolExecutor > pools)
  {
    this.aggregateService = aggregateService;
    this.pools = pools;
  }

  public synchronized void start(List< String > apis,
                                 Map< String, List< QueryParams > > params,
                                 String filePath,
                                 WriteMode mode,
                                 String format,
                                 int n,
                                 int t)
  {
    if (this.isRunning.get())
    {
      throw new IllegalStateException("Опрос API уже запущен");
    }

    if (n <= 0 || t < 0)
    {
      throw new IllegalArgumentException("Требуется n > 0 и t >= 0");
    }
    if (apis.isEmpty())
    {
      throw new IllegalArgumentException("Список API пуст");
    }
    for (String api : apis)
    {
      if (params.get(api) == null || params.get(api).isEmpty())
      {
        throw new IllegalArgumentException("Нет параметров для API " + api);
      }
    }

    Storage storage = StorageFactory.createStorage(format, filePath);
    if (mode == WriteMode.CREATE)
    {
      storage.write(List.of(), mode);
    }

    this.scheduledExecutor = this.pools.getObject();
    this.scheduledExecutor.setCorePoolSize(n);

    this.activeApis = apis.stream().distinct().toList();

    this.concurrency = n;
    this.delay = t;

    this.lastStorage = storage;
    this.lastFile = filePath;
    this.lastFormat = format;

    for (String api : this.activeApis)
    {
      Set< Map< String, String > > seen = new HashSet<>();
      for (QueryParams query : params.get(api))
      {
        if (t == 0)
        {
          repeatImmediately(this.scheduledExecutor, () -> executePollingTask(api, query, storage));
        }
        else if (seen.add(Map.copyOf(query.getParams())))
        {
          this.scheduledExecutor.scheduleWithFixedDelay(
            () -> executePollingTask(api, query, storage), 0, t, TimeUnit.SECONDS);
        }
      }
    }

    this.isRunning.set(true);
    log.info("Планировщик запущен. Потоков: {}, интервал: {} сек.", n, t);
  }

  private void repeatImmediately(ScheduledThreadPoolExecutor pool, Runnable poll)
  {
    pool.execute(new Runnable()
    {
      @Override
      public void run()
      {
        if (pool.isShutdown())
        {
          return;
        }

        poll.run();
        try
        {
          if (!pool.isShutdown())
          {
            pool.execute(this);
          }
        }
        catch (RejectedExecutionException e)
        {
          if (!pool.isShutdown())
          {
            throw e;
          }
        }
      }
    });
  }

  private void executePollingTask(String apiName,
                                  QueryParams query,
                                  Storage storage)
  {
    try
    {
      log.info("[START] {} {}", apiName, query.getParams());

      List< AggregatedRecord > records = this.aggregateService.aggregate(
        Collections.singletonList(apiName),
        Map.of(apiName, query));

      if (records.isEmpty())
      {
        log.warn("[END] {} {} EMPTY", apiName, query.getParams());
        return;
      }
      storage.write(records, WriteMode.APPEND);

      log.info("[END] {} {} OK ", apiName, query.getParams());
    }
    catch (StorageException e)
    {
      log.error("[END] {} {} ERROR (Storage): {}", apiName, query.getParams(), e.getMessage());
    }
    catch (RuntimeException e)
    {
      log.error("[END] {} {} ERROR ({}): {}", apiName, query.getParams(), e.getClass().getSimpleName(), e.getMessage());
    }
  }

  public synchronized void stop()
  {
    if (!this.isRunning.get())
    {
      return;
    }

    log.info("Остановка планировщика...");

    this.scheduledExecutor.shutdown();

    try
    {
      while (!this.scheduledExecutor.awaitTermination(30, TimeUnit.SECONDS))
      {
        log.warn("Ожидание завершения записи");
      }
    }
    catch (InterruptedException e)
    {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Остановка прервана", e);
    }

    this.isRunning.set(false);
  }

  public synchronized Map< String, Object > status()
  {
    return Map.of("running", isRunning(), "apis", isRunning() ? this.activeApis : List.of(),
      "n", this.concurrency, "t", this.delay);
  }

  public synchronized Storage storage(String file, String format, AppProperties defaults)
  {
    String path = file;
    String type = format;

    if (path == null)
    {
      path = this.lastStorage == null ? defaults.getDefaultFilePath() : this.lastFile;
    }

    if (type == null)
    {
      type = this.lastStorage == null ? defaults.getDefaultFormat() : this.lastFormat;
    }

    if (this.lastStorage != null && this.lastFormat.equalsIgnoreCase(type))
    {
      Path activePath = Path.of(this.lastFile).toAbsolutePath().normalize();
      if (activePath.equals(Path.of(path).toAbsolutePath().normalize()))
      {
        return this.lastStorage;
      }
    }

    return StorageFactory.createStorage(type, path);
  }

  @PreDestroy
  public void cleanUp()
  {
    stop();
  }

  public boolean isRunning()
  {
    return this.isRunning.get();
  }
}
