FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
# torch bản CPU cho nhẹ
RUN pip install --no-cache-dir torch torchvision --index-url https://download.pytorch.org/whl/cpu \
 && pip install --no-cache-dir -r requirements.txt
COPY configs configs
COPY src src
COPY models models
EXPOSE 8000
CMD ["uvicorn", "serve:app", "--app-dir", "src", "--host", "0.0.0.0", "--port", "8000"]
