FROM python:3.11-slim

WORKDIR /app

COPY services/platform-runtime/requirements.txt /tmp/runtime-requirements.txt
RUN pip install --no-cache-dir -r /tmp/runtime-requirements.txt

COPY services/platform-runtime /app/services/platform-runtime

WORKDIR /app/services/platform-runtime

ENV RUNTIME_HTTP_FALLBACK_ENABLED=false
ENV INFRA_BASE_URL=http://infrastructure:8020

EXPOSE 8011

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8011"]
