package org.example.storage;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.example.exception.StorageException;
import org.example.model.AggregatedRecord;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class CsvStorage implements Storage
{
  private final String path;

  public CsvStorage(String path)
  {
    if (path == null || path.isBlank())
    {
      throw new IllegalArgumentException("Переданный файл не должен быть пустым");
    }

    this.path = path;
  }

  @Override
  public synchronized void write(List< AggregatedRecord > record, WriteMode mode)
  {
    if (record == null)
    {
      throw new IllegalArgumentException("Передаваемый объект для записи в файл не должен быть пустым");
    }

    Path destination = Path.of(this.path);

    try (BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8,
      StandardOpenOption.CREATE,
      StandardOpenOption.WRITE,
      mode == WriteMode.CREATE
      ? StandardOpenOption.TRUNCATE_EXISTING
      : StandardOpenOption.APPEND);
      CSVPrinter csv = new CSVPrinter(writer, org.apache.commons.csv.CSVFormat.DEFAULT))
    {
      if (Files.size(destination) == 0)
      {
        csv.printRecord("source","param","field","value","timestamp");
      }

      for (AggregatedRecord row : record)
      {
        csv.printRecord(row.getSource(), row.getParam(), row.getField(), row.getValue(), row.getTimestamp());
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
    Path currPath = Path.of(this.path);
    if (!Files.exists(currPath))
    {
      return new ArrayList<>();
    }

    try (BufferedReader reader = Files.newBufferedReader(currPath);
      CSVParser csv = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(reader))
    {
      List< AggregatedRecord > records = new ArrayList<>();
      for (CSVRecord row : csv)
      {
        records.add(new AggregatedRecord(row.get("source"), row.get("param"), row.get("field"),
          Double.parseDouble(row.get("value")), LocalDateTime.parse(row.get("timestamp"))));
      }

      return records;
    }
    catch (IOException e)
    {
      throw new StorageException("Ошибка в чтении csv файла: " + this.path, e);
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
