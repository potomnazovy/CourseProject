package org.example.controller;

import org.example.core.PollingService;
import org.example.core.SchedulerService;
import org.example.model.AggregatedRecord;
import org.example.model.StartRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
@RestController
public class PollingController
{
  private final PollingService polling;
  private final SchedulerService scheduler;

  public PollingController(PollingService polling, SchedulerService scheduler)
  {
    this.polling = polling;
    this.scheduler = scheduler;
  }

  @PostMapping("/polling/start")
  public String start(@RequestBody(required = false) StartRequest request)
  {
    return this.polling.start(request);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity< String > invalid(IllegalArgumentException error)
  {
    return ResponseEntity.badRequest().body(error.getMessage());
  }

  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity< String > conflict(IllegalStateException error)
  {
    return ResponseEntity.status(409).body(error.getMessage());
  }

  @PostMapping("/polling/stop")
  public String stop()
  {
    this.scheduler.stop();
    return "Опрос остановлен";
  }

  @GetMapping("/polling/status")
  public Map< String, Object > status()
  {
    return this.scheduler.status();
  }

  @GetMapping({"/data", "/polling/data"})
  public List< AggregatedRecord > data(@RequestParam(required = false) String source,
                                       @RequestParam(required = false) String filePath,
                                       @RequestParam(required = false) String format)
  {
    return this.polling.read(source, filePath, format);
  }
}
