package org.example.controller;

import org.example.http.HttpClient;
import org.example.core.SchedulerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.CountDownLatch;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class PollingControllerTest
{
  @Autowired
  MockMvc mvc;

  @Autowired
  SchedulerService scheduler;

  @MockBean
  HttpClient http;

  @TempDir
  Path dir;

  @AfterEach
  public void stop()
  {
    scheduler.stop();
  }

  @ParameterizedTest
  @ValueSource(strings = {"csv","json"})
  public void writesActualMeasurements(String format) throws Exception
  {
    when(http.get(contains("coingecko"))).thenReturn("{\"bitcoin\":{\"usd\":0,\"eur\":null}}");

    when(http.get(contains("current="))).thenReturn(
      "{\"current\":{\"time\":\"2026-11-30T12:00\",\"temperature_2m\":8,\"wind_speed_10m\":4}}");

    String body = """
      {"apis":["weather","crypto"],"format":"%s","file":"%s","mode":"create","t":10,
       "sources":{"weather":[{"latitude":"40.71","longitude":"-74.00"}],
       "crypto":[{"ids":"bitcoin","vs_currencies":"usd"},{"vs_currencies":"usd","ids":"bitcoin"}]}}
      """.formatted(format, dir.resolve("out." + format));

    mvc.perform(post("/polling/start")
      .contentType("application/json")
      .content(body))
      .andExpect(status()
      .isOk());

    mvc.perform(post("/polling/start"))
      .andExpect(status()
      .isConflict());

    mvc.perform(get("/polling/status"))
      .andExpect(jsonPath("$.running")
      .value(true))
      .andExpect(jsonPath("$.n")
      .value(3))
      .andExpect(jsonPath("$.t")
      .value(10));

    await().atMost(5, TimeUnit.SECONDS)
      .untilAsserted(() ->
      mvc.perform(get("/data"))
      .andExpect(jsonPath("$.length()")
      .value(3)));

    mvc.perform(post("/polling/stop"))
      .andExpect(status()
      .isOk());

    mvc.perform(get("/polling/data")
      .param("source","crypto"))
      .andExpect(jsonPath("$.length()")
      .value(1))
      .andExpect(jsonPath("$[0].field")
      .value("usd"))
      .andExpect(jsonPath("$[0].value").value(0.0));

    verify(http, times(1)).get(contains("coingecko"));
  }

  @Test
  public void zeroDelaySchedulesBothIdenticalEntries() throws Exception
  {
    CountDownLatch started = new CountDownLatch(2);
    CountDownLatch release = new CountDownLatch(1);

    when(http.get(contains("coingecko"))).thenAnswer(call ->
    {
      started.countDown();
      release.await();
      return "{\"bitcoin\":{\"usd\":1}}";
    });

    String body = """
      {"apis":["crypto"],"n":2,"t":0,"file":"%s","sources":{"crypto":[
        {"ids":"bitcoin","vs_currencies":"usd"},{"ids":"bitcoin","vs_currencies":"usd"}]}}
      """.formatted(dir.resolve("zero.json"));

    try
    {
      mvc.perform(post("/polling/start").contentType("application/json").content(body)).andExpect(status().isOk());
      assertTrue(started.await(2, TimeUnit.SECONDS));
    }
    finally
    {
      release.countDown();
      scheduler.stop();
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"n\":0}","{\"t\":-1}","{\"mode\":\"bad\"}","{\"format\":\"bad\"}","{\"apis\":[\"bad\"]}"})
  public void rejectsBadRequests(String body) throws Exception
  {
    mvc.perform(post("/polling/start")
      .contentType("application/json")
      .content(body))
      .andExpect(status().isBadRequest());
  }
}
