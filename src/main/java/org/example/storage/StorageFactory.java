package org.example.storage;

public class StorageFactory
{
  private StorageFactory() {}

  public static Storage createStorage(String format, String filePath)
  {
    if ("csv".equalsIgnoreCase(format))
    {
      return new CsvStorage(filePath);
    }
    if ("json".equalsIgnoreCase(format))
    {
      return new JsonStorage(filePath);
    }

    throw new IllegalArgumentException("Допустимые форматы: csv, json");
  }
}
