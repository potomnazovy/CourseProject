package org.example.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import org.example.adaptor.LocalDateTimeAdaptor;
import org.example.exception.StorageException;
import org.example.model.AggregatedRecord;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class JsonStorage implements Storage
{

  private final Gson gson = new GsonBuilder()
    .setPrettyPrinting()
    .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeAdaptor())
    .create();

  private final String path;

  public JsonStorage(String path)
  {
    if (path == null || path.isBlank())
    {
      throw new IllegalArgumentException("Переданный файл не должен быть пустым");
    }

    this.path = path;
  }

  @Override
  public synchronized void write(List< AggregatedRecord > records, WriteMode mode)
  {
    if (records == null)
    {
      throw new IllegalArgumentException("Передаваемый объект для записи в файл не должен быть пустым");
    }

    try
    {
      List< AggregatedRecord > toWrite = records;
      if (mode == WriteMode.APPEND)
      {
        List< AggregatedRecord > all = readAll();
        all.addAll(records);
        toWrite = all;
      }

      String json = this.gson.toJson(toWrite);
      Path destination = Path.of(path).toAbsolutePath();
      Path temp = Files.createTempFile(destination.getParent(), ".polling-", ".tmp");

      try
      {
        Files.writeString(temp, json);
        Files.move(temp, destination, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
          java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }
      finally
      {
        Files.deleteIfExists(temp);
      }
    }
    catch (IOException e)
    {
      throw new StorageException("Ошибка в записи в файл: " + this.path, e);
    }
  }

  @Override
  public synchronized List< AggregatedRecord > readAll()
  {
    try
    {
      Path currPath = Path.of(this.path);
      if (!Files.exists(currPath))
      {
        return new ArrayList<>();
      }

      String json = Files.readString(currPath);

      Type aggragatedType = new TypeToken< List< AggregatedRecord > >(){}.getType();
      if (json.isBlank())
      {
        return new ArrayList<>();
      }

      List< AggregatedRecord > records = this.gson.fromJson(json, aggragatedType);
      if (records == null)
      {
        throw new JsonSyntaxException("Ожидается массив записей");
      }

      return records;
    }
    catch (IOException e)
    {
      throw new StorageException("Ошибка в чтении json файла: " + this.path, e);
    }
  }

  @Override
  public synchronized List< AggregatedRecord > readBySource(String source)
  {
    if (source == null || source.isBlank())
    {
      throw new IllegalArgumentException("Источник должен быть указан");
    }

    return readAll().stream().filter(r -> source.equals(r.getSource())).toList();
  }
}
