package org.example.core;

import org.example.model.*;
import org.example.source.ApiSource;
import org.example.storage.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class PollingService
{
  private final SchedulerService schedulerService;
  private final Map< String, List< QueryParams > > defParams;
  private final Map< String, ApiSource > sources;
  private final AppProperties appProperties;

  @Autowired
  public PollingService(
    SchedulerService schedulerService,
    Map< String, List< QueryParams > > defParams,
    AppProperties appProperties, Map< String, ApiSource > sources)
  {
    if (schedulerService == null)
    {
      throw new IllegalArgumentException("Переданный планировщик не должен быть null");
    }

    if (defParams == null)
    {
      throw new IllegalArgumentException("Переданные параметры не должны быть null");
    }

    this.schedulerService = schedulerService;
    this.defParams = defParams;
    this.sources = sources;
    this.appProperties = appProperties;
  }

  public String start(StartRequest request)
  {
    if (request == null)
    {
      request = new StartRequest();
    }

    int n = (request.getN() != null)
      ? request.getN()
      : this.appProperties.getDefaultN();

    int t = (request.getT() != null)
      ? request.getT()
      : this.appProperties.getDefaultT();

    String filePath = (request.getFile() != null)
      ? request.getFile()
      : this.appProperties.getDefaultFilePath();

    String modeStr = (request.getMode() != null)
      ? request.getMode()
      : this.appProperties.getDefaultMode();

    WriteMode mode = WriteMode.valueOf(modeStr.toUpperCase(Locale.ROOT));

    String format = (request.getFormat() != null)
      ? request.getFormat()
      : this.appProperties.getDefaultFormat();

    List< String > apis = (request.getApis() != null)
      ? request.getApis()
      : this.appProperties.getDefaultApis();

    Map< String, List< QueryParams > > params = new TreeMap<>(this.defParams);
    if (request.getSources() != null)
    {
      if (!this.sources.keySet().containsAll(request.getSources().keySet()))
      {
        throw new IllegalArgumentException("Неизвестный источник в sources");
      }

      params.putAll(convertToQueryParams(request.getSources()));
    }
    if (apis.stream().anyMatch(name -> name == null || !this.sources.containsKey(name)))
    {
      throw new IllegalArgumentException("Неизвестное имя API");
    }

    for (String api : apis)
    {
      params.getOrDefault(api, List.of()).forEach(this.sources.get(api)::validate);
    }

    this.schedulerService.start(apis, params, filePath, mode, format, n, t);

    return "Опрос успешно запущен. Потоков: " + n + ", интервал: " + t + " сек.";
  }

  public List< AggregatedRecord > read(String source, String file, String format)
  {
    Storage storage = this.schedulerService.storage(file, format, this.appProperties);
    return source == null ? storage.readAll() : storage.readBySource(source);
  }

  private Map< String, List< QueryParams > > convertToQueryParams(
    Map< String, List< Map< String, String > > > sources)
  {
    Map< String, List< QueryParams > > result = new TreeMap<>();

    for (Map.Entry< String, List< Map< String, String > > > source : sources.entrySet())
    {
      List< QueryParams > list = new ArrayList<>();
      if (source.getValue() == null || source.getValue().isEmpty())
      {
        throw new IllegalArgumentException("Пустой список запросов");
      }

      for (Map< String, String > map : source.getValue())
      {
        if (map == null || map.isEmpty())
        {
          throw new IllegalArgumentException("Пустой набор параметров");
        }

        QueryParams params = new QueryParams();
        for (Map.Entry< String, String > entry : map.entrySet())
        {
          params.add(entry.getKey(), entry.getValue());
        }

        list.add(params);
      }

      result.put(source.getKey(), list);
    }

    return result;
  }
}
