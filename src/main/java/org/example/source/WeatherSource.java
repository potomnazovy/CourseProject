package org.example.source;

import com.google.gson.Gson;
import org.example.model.AggregatedRecord;
import org.example.model.QueryParams;
import org.example.source.dto.WeatherResponse;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component("weather")
public class WeatherSource implements ApiSource
{
  private static final String BASE_URL = "https://api.open-meteo.com/v1/forecast";

  @Override
  public void validate(QueryParams params)
  {
    coordinate(params, "latitude", 90);
    coordinate(params, "longitude", 180);
  }

  private void coordinate(QueryParams params, String name, int limit)
  {
    double value = Double.parseDouble(params.getParams().getOrDefault(name, ""));
    if (!Double.isFinite(value) || Math.abs(value) > limit)
    {
      throw new IllegalArgumentException("Недопустимая координата: " + name);
    }
  }

  @Override
  public String getName()
  {
    return "weather";
  }

  @Override
  public String buildUrl(QueryParams params)
  {
    QueryParams effective = new QueryParams();
    params.getParams().forEach(effective::add);

    if (!effective.getParams().containsKey("current") && !effective.getParams().containsKey("hourly"))
    {
      effective.add("current", "temperature_2m,wind_speed_10m");
    }

    return BASE_URL + "?" + effective.toQueryString();
  }

  @Override
  public List< AggregatedRecord > parse(String json, QueryParams params)
  {
    Gson gson = new Gson();

    WeatherResponse response = gson.fromJson(json, WeatherResponse.class);

    if (response == null)
    {
      return Collections.emptyList();
    }

    List< AggregatedRecord > list = new ArrayList<>();

    String latitude = params.getParams().getOrDefault("latitude", "0");
    String longitude = params.getParams().getOrDefault("longitude", "0");
    String location = latitude + ";" + longitude;

    WeatherResponse.Current current = response.getCurrent();
    if (current != null)
    {
      LocalDateTime time = LocalDateTime.parse(current.getTime());
      if (current.getTemperature_2m() != null)
      {
        list.add(new AggregatedRecord(getName(), location, "temperature_2m", current.getTemperature_2m(), time));
      }
      if (current.getWind_speed_10m() != null)
      {
        list.add(new AggregatedRecord(getName(), location, "wind_speed_10m", current.getWind_speed_10m(), time));
      }
    }

    WeatherResponse.Hourly hourly = response.getHourly();

    if (hourly != null && hourly.getTime() != null)
    {
      List< String > times = hourly.getTime();
      List< Double > temps = hourly.getTemperature_2m();
      List< Double > winds = hourly.getWind_speed_10m();

      int limit = Math.min(24, times.size());

      for (int i = 0; i < limit; ++i)
      {
        if (temps != null && temps.size() > i && temps.get(i) != null)
        {
          LocalDateTime forecastTime = LocalDateTime.parse(times.get(i));
          double forecastTemp = temps.get(i);

          list.add(new AggregatedRecord("weather", location,
            "hourly_temperature", forecastTemp, forecastTime));
        }
      }

      for (int i = 0; i < limit; ++i)
      {
        if (winds != null && winds.size() > i && winds.get(i) != null)
        {
          LocalDateTime forecastTime = LocalDateTime.parse(times.get(i));
          double forecastWind = winds.get(i);

          list.add(new AggregatedRecord("weather", location,
            "hourly_wind", forecastWind, forecastTime));
        }
      }
    }

    return list;
  }
}
