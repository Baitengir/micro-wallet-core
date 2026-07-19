# --- Этап 1: Сборка (Build Stage) ---
# Используем актуальный и поддерживаемый образ с JDK 17 на базе Alpine Linux (очень легкий)
FROM eclipse-temurin:17-jdk-alpine AS builder

# Указываем рабочую директорию внутри контейнера сборщика
WORKDIR /build

# Копируем исходный код из папки src хоста в папку src контейнера
COPY src/ ./src/

# Компилируем Java-класс. Байт-код (.class) сохранится в папку out/
RUN mkdir out && javac -d out src/WalletServer.java

# --- Этап 2: Запуск (Run Stage) ---
# Используем легкий образ JRE (только среда выполнения, без компилятора) для безопасности и легкости
FROM eclipse-temurin:17-jre-alpine

# Указываем рабочую директорию для запускаемого приложения
WORKDIR /app

# Копируем только скомпилированный байт-код из предыдущего этапа (builder)
COPY --from=builder /build/out ./out

# Объявляем, что контейнер будет слушать порт 8081
EXPOSE 8081

# Запускаем наше приложение
CMD ["java", "-cp", "out", "WalletServer"]