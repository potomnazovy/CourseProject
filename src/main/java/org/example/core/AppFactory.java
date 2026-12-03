package org.example.core;

import org.example.http.HttpClient;
import org.example.http.JavaHttpClient;
import org.example.model.QueryParams;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledThreadPoolExecutor;

@Configuration
public class AppFactory
{
  private final AppProperties appProperties;

  @Autowired
  public AppFactory(AppProperties appProperties)
  {
    this.appProperties = appProperties;
  }

  @Bean
  @Scope("prototype")
  public ScheduledThreadPoolExecutor pollingPool()
  {
    return new ScheduledThreadPoolExecutor(1);
  }

  @Bean
  public HttpClient httpClient()
  {
    return new JavaHttpClient();
  }

  @Bean
  public Map< String, List< QueryParams > > defaultParams()
  {
    return this.appProperties.convertSourcesToQueryParams();
  }
}
