import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WalletServer {
    private static final int PORT = 8081;
    private static double walletBalance = 1000.0;

    public static void main(String[] args) {
        System.out.println("Стартуем многопоточный сервер микрокошелька на порту " + PORT + "...");

        // Создаем пул потоков (например, фиксированный на 10 потоков).
        // Это значит, что наш сервер сможет обрабатывать 10 запросов ОДНОВРЕМЕННО.
        ExecutorService threadPool = Executors.newFixedThreadPool(10);

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                // Ждем подключение. accept() по-прежнему блокирующий.
                Socket clientSocket = serverSocket.accept();

                // Как только клиент подключился, мы отдаем задачу в пул потоков и сразу же
                // возвращаемся наверх цикла ждать следующего клиента!
                threadPool.submit(() -> {
                    try (Socket socket = clientSocket) { // socket закроется автоматически
                        handleClient(socket);
                    } catch (Exception e) {
                        System.err.println("Ошибка обработки клиента в потоке " + Thread.currentThread().getName() + ": " + e.getMessage());
                    }
                });
            }
        } catch (IOException e) {
            System.err.println("Не удалось запустить сервер на порту " + PORT);
            e.printStackTrace();
        } finally {
            threadPool.shutdown();
        }
    }

    private static void handleClient(Socket clientSocket) throws IOException {
        // Поток для чтения текстовых данных от клиента
        BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.UTF_8));
        // Поток для отправки байтовых данных обратно клиенту
        OutputStream out = clientSocket.getOutputStream();

        // 1. Читаем стартовую строку HTTP-запроса (например: "GET /balance HTTP/1.1")
        String initialLine = in.readLine();
        if (initialLine == null) return;

        System.out.println("\n[ВХОДЯЩИЙ ЗАПРОС]: " + initialLine);

        // Парсим метод (GET/POST) и URL (эндпоинт)
        String[] parts = initialLine.split(" ");
        String method = parts[0];
        String path = parts[1];

        // Читаем все заголовки HTTP-запроса, пока не встретим пустую строку
        String headerLine;
        while ((headerLine = in.readLine()) != null && !headerLine.isEmpty()) {
            System.out.println("Заголовок: " + headerLine);
        }

        // 2. Роутинг и бизнес-логика
        String jsonResponse;
        String httpStatus;

        if ("GET".equals(method) && "/balance".equals(path)) {
            httpStatus = "200 OK";
            jsonResponse = "{\"balance\": " + walletBalance + ", \"currency\": \"KGS\"}";
        } else {
            httpStatus = "404 Not Found";
            jsonResponse = "{\"error\": \"Endpoint not found\"}";
        }

        // 3. Формируем сырой HTTP-ответ по спецификации RFC
        byte[] responseBytes = jsonResponse.getBytes(StandardCharsets.UTF_8);

        // Формируем заголовки ответа. Важно: разделение строк должно быть \r\n (CRLF)
        String rawHttpHeaders = "HTTP/1.1 " + httpStatus + "\r\n" +
                "Content-Type: application/json; charset=UTF-8\r\n" +
                "Content-Length: " + responseBytes.length + "\r\n" +
                "Connection: close\r\n" +
                "\r\n"; // Обязательная пустая строка, отделяющая заголовки от тела ответа!

        // Отправляем заголовки в сокет
        out.write(rawHttpHeaders.getBytes(StandardCharsets.UTF_8));
        // Отправляем само тело (JSON-строку в виде байт)
        out.write(responseBytes);
        out.flush();
    }

    private static void handleClientPost(Socket clientSocket) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.UTF_8));
        OutputStream out = clientSocket.getOutputStream();

        // 1. Читаем стартовую строку
        String initialLine = in.readLine();
        if (initialLine == null) return;

        System.out.println("\n[ВХОДЯЩИЙ ЗАПРОС]: " + initialLine);

        String[] parts = initialLine.split(" ");
        String method = parts[0];
        String path = parts[1];

        // Переменная для хранения длины тела запроса
        int contentLength = 0;

        // Читаем заголовки и ищем Content-Length
        String headerLine;
        while ((headerLine = in.readLine()) != null && !headerLine.isEmpty()) {
            System.out.println("Заголовок: " + headerLine);

            // Регистронезависимо ищем длину контента
            if (headerLine.toLowerCase().startsWith("content-length:")) {
                contentLength = Integer.parseInt(headerLine.substring(15).trim());
            }
        }

        // Читаем тело запроса, если оно есть (обычно для POST/PUT)
        String requestBody = "";
        if (contentLength > 0) {
            char[] bodyBuffer = new char[contentLength];
            // Читаем ровно столько символов, сколько указано в Content-Length
            int read = in.read(bodyBuffer, 0, contentLength);
            requestBody = new String(bodyBuffer, 0, read);
            System.out.println("[ТЕЛО ЗАПРОСА]: " + requestBody);
        }

        // 2. Логика роутинга
        String jsonResponse;
        String httpStatus;

        if ("GET".equals(method) && "/balance".equals(path)) {
            httpStatus = "200 OK";
            jsonResponse = "{\"balance\": " + walletBalance + ", \"currency\": \"KGS\"}";

        } else if ("POST".equals(method) && "/top-up".equals(path)) {
            // Парсим JSON вручную без библиотек (ищем число после "amount")
            try {
                double amount = parseAmountFromJson(requestBody);
                if (amount <= 0) {
                    httpStatus = "400 Bad Request";
                    jsonResponse = "{\"error\": \"Сумма пополнения должна быть больше 0\"}";
                } else {
                    walletBalance += amount; // Меняем баланс в памяти!
                    httpStatus = "200 OK";
                    jsonResponse = "{\"status\": \"success\", \"new_balance\": " + walletBalance + "}";
                }
            } catch (Exception e) {
                httpStatus = "400 Bad Request";
                jsonResponse = "{\"error\": \"Неверный формат JSON\"}";
            }

        } else {
            httpStatus = "404 Not Found";
            jsonResponse = "{\"error\": \"Endpoint not found\"}";
        }

        // 3. Отправка ответа
        byte[] responseBytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
        String rawHttpHeaders = "HTTP/1.1 " + httpStatus + "\r\n" +
                "Content-Type: application/json; charset=UTF-8\r\n" +
                "Content-Length: " + responseBytes.length + "\r\n" +
                "Connection: close\r\n" +
                "\r\n";

        out.write(rawHttpHeaders.getBytes(StandardCharsets.UTF_8));
        out.write(responseBytes);
        out.flush();
    }

    // Простейший парсер JSON на коленке
    private static double parseAmountFromJson(String json) {
        // Ищем что-то вроде "amount": 150 или "amount":150.0
        String clean = json.replaceAll("[\\s{}\"]", ""); // убираем пробелы, кавычки и скобки
        String[] pairs = clean.split(",");
        for (String pair : pairs) {
            String[] keyValue = pair.split(":");
            if ("amount".equals(keyValue[0])) {
                return Double.parseDouble(keyValue[1]);
            }
        }
        throw new IllegalArgumentException("Поле amount не найдено");
    }
}
