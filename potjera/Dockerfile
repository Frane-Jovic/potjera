# Potjera server (aiohttp + WebSocket) — za hostanje na VPS-u / Docker hostu.
# Build:  docker build -t potjera potjera
# Run:    docker run -d --name potjera -p 8080:8080 --restart unless-stopped potjera
FROM python:3.12-slim

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY server.py kviz_podaci.json ./
COPY static ./static

ENV PYTHONUNBUFFERED=1
EXPOSE 8080

CMD ["python", "server.py"]
