package org.example.source;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.example.model.AggregatedRecord;
import org.example.model.QueryParams;
import org.springframework.stereotype.Component;

import java.lang.reflect.Type;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component("crypto")
public class CryptoSource implements ApiSource
{
  private static final String BASE_URL = "https://api.coingecko.com/api/v3/simple/price";

  @Override
  public void validate(QueryParams params)
  {
    if (params.getParams().getOrDefault("ids", "").isBlank() ||
      params.getParams().getOrDefault("vs_currencies", "").isBlank())
    {
      throw new IllegalArgumentException("crypto: укажите ids и vs_currencies");
    }
  }

  @Override
  public String getName()
  {
    return "crypto";
  }

  @Override
  public String buildUrl(QueryParams params)
  {
    return BASE_URL + "?" + params.toQueryString();
  }

  @Override
  public List< AggregatedRecord > parse(String json, QueryParams params)
  {
    Type type = new TypeToken< Map< String, Map< String, Double > > >(){}.getType();
    Map< String, Map< String, Double > > prices = new Gson().fromJson(json, type);

    LocalDateTime time = LocalDateTime.now().withNano(0);
    List< AggregatedRecord > records = new ArrayList<>();
    prices.forEach((coin, fields) -> fields.forEach((field, value) ->
    {
      if (value != null)
      {
        records.add(new AggregatedRecord(getName(), coin, field, value, time));
      }
    }));

    return records;
  }
}
