FROM eclipse-temurin:25-jre
RUN apt-get update && apt-get install -y curl tesseract-ocr tesseract-ocr-fra tesseract-ocr-nld tesseract-ocr-eng \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY build/libs/*.jar app.jar
EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD curl -f http://localhost:8000/ || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
