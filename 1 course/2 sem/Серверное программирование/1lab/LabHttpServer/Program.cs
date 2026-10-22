using System;
using System.IO;
using System.Net;
using System.Text;
using System.Threading.Tasks;

class Program
{
    // Адрес сервера
    private static readonly string Prefix = "http://localhost:8080/";

    // Папка, из которой будут раздаваться файлы
    private static readonly string RootDirectory = Path.Combine(Directory.GetCurrentDirectory(), "wwwroot");

    // Файл лога
    private static readonly string LogFilePath = Path.Combine(Directory.GetCurrentDirectory(), "logs", "server.log");

    static async Task Main(string[] args)
    {
        Directory.CreateDirectory(RootDirectory);
        Directory.CreateDirectory(Path.GetDirectoryName(LogFilePath)!);

        HttpListener listener = new HttpListener();
        listener.Prefixes.Add(Prefix);

        try
        {
            listener.Start();
            Console.WriteLine("Сервер запущен.");
            Console.WriteLine($"Адрес: {Prefix}");
            Console.WriteLine($"Корневая папка сайта: {RootDirectory}");
            Console.WriteLine("Для остановки нажми Ctrl + C");

            // Бесконечный цикл ожидания запросов
            while (true)
            {
                HttpListenerContext context = await listener.GetContextAsync();
                _ = Task.Run(() => HandleRequest(context));
            } // Сервер постоянно ждёт новые подключения
        }
        catch (HttpListenerException ex)
        {
            Console.WriteLine("Ошибка запуска HttpListener:");
            Console.WriteLine(ex.Message);
            Console.WriteLine();
            Console.WriteLine("Если Windows не даёт запустить сервер, попробуй запустить VSCode от имени администратора.");
        }
        catch (Exception ex)
        {
            Console.WriteLine("Ошибка:");
            Console.WriteLine(ex.Message);
        }
        finally
        {
            if (listener.IsListening)
            {
                listener.Stop();
            }
        }
    }

    static async Task HandleRequest(HttpListenerContext context)
    {
        int statusCode = 500; 
        string requestPath = context.Request.Url?.AbsolutePath ?? "/";
        string clientIp = context.Request.RemoteEndPoint?.Address.ToString() ?? "Unknown";

        try
        {
            // Обработка только GET
            if (context.Request.HttpMethod != "GET")
            {
                statusCode = 405;
                context.Response.StatusCode = statusCode;
                context.Response.ContentType = "text/plain; charset=utf-8";

                byte[] methodNotAllowed = Encoding.UTF8.GetBytes("405 Method Not Allowed");  // Если придёт не GET, а POST, сервер вернёт 405 Method Not Allowed
                await context.Response.OutputStream.WriteAsync(methodNotAllowed, 0, methodNotAllowed.Length);
                return;
            }

            // Поиск файла
            string relativePath = requestPath.TrimStart('/');

            if (string.IsNullOrWhiteSpace(relativePath))
            {
                relativePath = "page.html";
            }

            relativePath = relativePath.Replace('/', Path.DirectorySeparatorChar);

            string fullPath = Path.GetFullPath(Path.Combine(RootDirectory, relativePath));
            string rootFullPath = Path.GetFullPath(RootDirectory);

            // Защита от выхода за пределы папки wwwroot
            if (!fullPath.StartsWith(rootFullPath, StringComparison.OrdinalIgnoreCase))
            {
                statusCode = 403;
                context.Response.StatusCode = statusCode;
                context.Response.ContentType = "text/plain; charset=utf-8";

                byte[] forbidden = Encoding.UTF8.GetBytes("403 Forbidden");
                await context.Response.OutputStream.WriteAsync(forbidden, 0, forbidden.Length);
                return;
            }

            if (File.Exists(fullPath))
            {
                byte[] fileBytes = await File.ReadAllBytesAsync(fullPath);  // Если файл найден, сервер читает его и отправляет клиенту

                statusCode = 200;
                context.Response.StatusCode = statusCode;
                context.Response.ContentType = GetContentType(fullPath);
                context.Response.ContentLength64 = fileBytes.Length;

                await context.Response.OutputStream.WriteAsync(fileBytes, 0, fileBytes.Length);
            }
            else
            {
                statusCode = 404;
                context.Response.StatusCode = statusCode;
                context.Response.ContentType = "text/plain; charset=utf-8";

                byte[] notFound = Encoding.UTF8.GetBytes("404 Not Found"); // Если файла нетсв
                await context.Response.OutputStream.WriteAsync(notFound, 0, notFound.Length);
            }
        }
        catch (Exception ex)
        {
            statusCode = 500;
            context.Response.StatusCode = statusCode;
            context.Response.ContentType = "text/plain; charset=utf-8";

            byte[] errorBytes = Encoding.UTF8.GetBytes("500 Internal Server Error\n" + ex.Message);
            await context.Response.OutputStream.WriteAsync(errorBytes, 0, errorBytes.Length);
        }
        finally
        {
            await LogRequest(DateTime.Now, clientIp, requestPath, statusCode);
            context.Response.OutputStream.Close();
        }
    }

    static string GetContentType(string path)
    {
        string extension = Path.GetExtension(path).ToLowerInvariant();

        return extension switch
        {
            ".html" => "text/html; charset=utf-8",
            ".htm" => "text/html; charset=utf-8",
            ".css" => "text/css; charset=utf-8",
            ".js" => "application/javascript; charset=utf-8",
            ".txt" => "text/plain; charset=utf-8",
            ".json" => "application/json; charset=utf-8",
            ".png" => "image/png",
            ".jpg" => "image/jpeg",
            ".jpeg" => "image/jpeg",
            ".gif" => "image/gif",
            ".svg" => "image/svg+xml",
            ".ico" => "image/x-icon",
            _ => "application/octet-stream"
        };
    }

    static async Task LogRequest(DateTime dateTime, string clientIp, string path, int statusCode)
    {
        string logLine = $"[{dateTime:yyyy-MM-dd HH:mm:ss}] IP: {clientIp} | Path: {path} | Status: {statusCode}{Environment.NewLine}";
        await File.AppendAllTextAsync(LogFilePath, logLine);
    }
}