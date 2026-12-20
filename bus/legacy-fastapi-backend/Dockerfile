FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY main.py .
ENV DB_PATH=/data/bus.db
VOLUME /data
EXPOSE 8000
# Diqqat: bitta worker (jonli avtobus holati xotirada saqlanadi)
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000"]
