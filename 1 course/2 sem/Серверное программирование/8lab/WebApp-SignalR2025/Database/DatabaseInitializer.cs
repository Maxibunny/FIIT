using Microsoft.Data.Sqlite;

namespace WebApp_SignalR2025.Database;

public static class DatabaseInitializer
{
    public static void Initialize(WebApplication app)
    {
        var dataDirectory = Path.Combine(app.Environment.ContentRootPath, "data");
        Directory.CreateDirectory(dataDirectory);

        var databasePath = Path.Combine(dataDirectory, "Greenswamp.db");
        var schemaPath = Path.Combine(dataDirectory, "schema.sql");

        if (File.Exists(databasePath))
        {
            return;
        }

        if (!File.Exists(schemaPath))
        {
            throw new FileNotFoundException(
                "Файл schema.sql не найден. Положи его в WebApp-SignalR2025/data/schema.sql",
                schemaPath);
        }

        var connectionString = app.Configuration.GetConnectionString("SQLiteConnection");

        using var connection = new SqliteConnection(connectionString);
        connection.Open();

        var schemaSql = File.ReadAllText(schemaPath);

        using var command = connection.CreateCommand();
        command.CommandText = schemaSql;
        command.ExecuteNonQuery();
    }
}