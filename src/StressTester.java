import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class StressTester {
    private static final String TARGET_URL = "http://localhost:8081/top-up";
    private static final int TOTAL_REQUESTS = 200; // Всего сделаем 200 запросов
    private static final int CONCURRENT_THREADS = 10; // В 10 параллельных потоков

    public static void main(String[] args) throws InterruptedException {
        System.out.println("Запуск стресс-теста...");
        System.out.println("Будет отправлено " + TOTAL_REQUESTS + " запросов в " + CONCURRENT_THREADS + " потоков.");

        // Создаем пул потоков для отправки запросов
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREADS);

        // Современный HTTP-клиент из стандартной Java (начиная с Java 11)
        HttpClient client = HttpClient.newHttpClient();

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);

        long startTime = System.currentTimeMillis();

        for (int i = 0; i < TOTAL_REQUESTS; i++) {
            executor.submit(() -> {
                try {
                    // Формируем POST-запрос на пополнение 10.0 сом
                    HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create(TARGET_URL))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"amount\": 10.0}"))
                            .build();

                    // Отправляем запрос синхронно внутри потока сборщика нагрузки
                    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

                    if (response.statusCode() == 200) {
                        successCount.incrementAndGet();
                    } else {
                        errorCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                }
            });
        }

        // Завершаем работу пула потоков и ждем, пока все отправят запросы
        executor.shutdown();
        boolean finished = executor.awaitTermination(1, TimeUnit.MINUTES);

        long endTime = System.currentTimeMillis();

        System.out.println("\n=== РЕЗУЛЬТАТЫ СТРЕСС-ТЕСТА ===");
        System.out.println("Успешных запросов: " + successCount.get());
        System.out.println("Ошибок/Неудачных: " + errorCount.get());
        System.out.println("Время выполнения: " + (endTime - startTime) + " мс");
        System.out.println("================================\n");
        System.out.println("Теперь проверь баланс в кошельке через curl!");
    }
}
