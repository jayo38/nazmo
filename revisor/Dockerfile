FROM node:24-slim AS node

FROM python:3.13-slim
# fpcalc (huella de audio), ffmpeg (audio) y node (lo necesita yt-dlp para YouTube)
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg libchromaprint-tools \
 && rm -rf /var/lib/apt/lists/*
COPY --from=node /usr/local/bin/node /usr/local/bin/node
RUN pip install --no-cache-dir mutagen "yt-dlp[default]"
COPY app/ /app/
WORKDIR /app
ENV PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1 HOME=/tmp
CMD ["python3", "api.py"]
