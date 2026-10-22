using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

class Program
{
    private static readonly string Prefix = "http://localhost:8080/";
    private static readonly string RootDirectory = Path.Combine(Directory.GetCurrentDirectory(), "wwwroot");
    private static readonly string LogFilePath = Path.Combine(Directory.GetCurrentDirectory(), "logs", "server.log");

    // Список всех активных запросов
    // Чтобы дождаться их завершения при остановке сервера
    private static readonly List<Task> ActiveRequests = new List<Task>();
    private static readonly object TasksLock = new object();

    private static volatile bool IsStopping = false;

    static async Task Main(string[] args)
    {
        Directory.CreateDirectory(RootDirectory);
        Directory.CreateDirectory(Path.GetDirectoryName(LogFilePath)!);

        using HttpListener listener = new HttpListener();
        listener.Prefixes.Add(Prefix);

        var shutdownSignal = new TaskCompletionSource<bool>();

        Console.CancelKeyPress += (sender, e) =>
        {
            e.Cancel = true;
            if (!IsStopping)
            {
                Console.WriteLine("\nПолучен сигнал остановки...");
                IsStopping = true;
                shutdownSignal.TrySetResult(true);
            }
        };

        try
        {
            listener.Start();
            Console.WriteLine("Сервер запущен.");
            Console.WriteLine($"Адрес: {Prefix}");
            Console.WriteLine($"Корневая папка: {RootDirectory}");
            Console.WriteLine("Для остановки нажми Ctrl + C");

            while (!IsStopping)
            {
                Task<HttpListenerContext> getContextTask;

                try
                {
                    // Асинхронное ожидание входящего HTTP-запроса
                    // Метод НЕ блокирует поток — сервер может параллельно выполнять другие задачи
                    getContextTask = listener.GetContextAsync();
                }
                catch (Exception ex)
                {
                    Console.WriteLine($"Ошибка при ожидании запроса: {ex.Message}");
                    break;
                }

                // Ждём либо новый запрос, либо сигнал остановки сервера
                // Асинхронное ожидание первого завершившегося Task
                Task completedTask = await Task.WhenAny(getContextTask, shutdownSignal.Task);

                if (completedTask == shutdownSignal.Task)
                {
                    break;
                }

                HttpListenerContext context;

                try
                {
                    context = await getContextTask;
                }
                catch (HttpListenerException)
                {
                    break;
                }
                catch (ObjectDisposedException)
                {
                    break;
                }

                // Запускаем обработку запроса в отдельной асинхронной задаче Task
                // Каждый клиент обрабатывается независимо
                Task requestTask = HandleRequest(context);

                lock (TasksLock)
                {
                    // Добавляем задачу обработки запроса в список активных задач
                    ActiveRequests.Add(requestTask);
                }

                _ = requestTask.ContinueWith(t =>
                {
                    lock (TasksLock)
                    {
                        // После завершения запроса удаляем его из списка активных задач
                        ActiveRequests.Remove(t);
                    }

                    if (t.Exception != null)
                    {
                        Console.WriteLine("Ошибка в задаче обработки запроса:");
                        Console.WriteLine(t.Exception.GetBaseException().Message);
                    }
                });
            }
        }
        catch (HttpListenerException ex)
        {
            Console.WriteLine("Ошибка HttpListener:");
            Console.WriteLine(ex.Message);
        }
        catch (Exception ex)
        {
            Console.WriteLine("Общая ошибка:");
            Console.WriteLine(ex.Message);
        }
        finally
        {
            Console.WriteLine("Остановка приема новых запросов...");

            if (listener.IsListening)
            {
                listener.Stop();
            }

            Task[] remainingTasks;

            lock (TasksLock)
            {
                remainingTasks = ActiveRequests.ToArray();
            }

            Console.WriteLine($"Ожидание завершения активных запросов: {remainingTasks.Length}");

            try
            {
                await Task.WhenAll(remainingTasks);  // Завершить обработку всех запросов перед остановкой сервера
            }
            catch
            {
                // Ошибки отдельных задач уже обработаны выше
            }

            Console.WriteLine("Все запросы завершены. Сервер остановлен.");
        }
    }

    // Асинхронный метод обработки одного HTTP-запроса
    // Работает независимо от других запросов
    static async Task HandleRequest(HttpListenerContext context)
    {
        int statusCode = 500;
        string requestPath = context.Request.Url?.AbsolutePath ?? "/";
        string clientIp = context.Request.RemoteEndPoint?.Address.ToString() ?? "Unknown";

        try
        {
            if (context.Request.HttpMethod != "GET")
            {
                statusCode = 405;
                context.Response.StatusCode = statusCode;
                context.Response.ContentType = "text/plain; charset=utf-8";

                byte[] responseBytes = Encoding.UTF8.GetBytes("405 Method Not Allowed");
                // Асинхронная отправка данных клиенту
                // Не блокирует поток сервера
                await context.Response.OutputStream.WriteAsync(responseBytes, 0, responseBytes.Length);
                return;
            }

            string relativePath = requestPath.TrimStart('/');

            if (string.IsNullOrWhiteSpace(relativePath))
            {
                relativePath = "page.html";
            }

            relativePath = relativePath.Replace('/', Path.DirectorySeparatorChar);

            string fullPath = Path.GetFullPath(Path.Combine(RootDirectory, relativePath));
            string rootFullPath = Path.GetFullPath(RootDirectory);

            if (!fullPath.StartsWith(rootFullPath, StringComparison.OrdinalIgnoreCase))
            {
                statusCode = 403;
                context.Response.StatusCode = statusCode;
                context.Response.ContentType = "text/plain; charset=utf-8";

                byte[] responseBytes = Encoding.UTF8.GetBytes("403 Forbidden");
                await context.Response.OutputStream.WriteAsync(responseBytes, 0, responseBytes.Length);
                return;
            }

            if (File.Exists(fullPath))
            {
                // Асинхронное чтение файла с диска
                // Позволяет не блокировать поток при работе с файловой системой
                byte[] fileBytes = await File.ReadAllBytesAsync(fullPath);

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

                byte[] responseBytes = Encoding.UTF8.GetBytes("404 Not Found");
                await context.Response.OutputStream.WriteAsync(responseBytes, 0, responseBytes.Length);
            }
        }
        catch (Exception ex)
        {
            statusCode = 500;

            try
            {
                context.Response.StatusCode = statusCode;
                context.Response.ContentType = "text/plain; charset=utf-8";

                byte[] responseBytes = Encoding.UTF8.GetBytes("500 Internal Server Error\n" + ex.Message);
                await context.Response.OutputStream.WriteAsync(responseBytes, 0, responseBytes.Length);
            }
            catch
            {
                // Если ответ уже нельзя отправить — просто игнорируем
            }
        }
        finally
        {
            await LogRequest(DateTime.Now, clientIp, requestPath, statusCode);

            try
            {
                context.Response.OutputStream.Close();
            }
            catch
            {
            }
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
        // Асинхронная запись в лог-файла
        await File.AppendAllTextAsync(LogFilePath, logLine);
    }
}