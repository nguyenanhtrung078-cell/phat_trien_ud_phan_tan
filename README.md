# Distributed Order Processing System

> **Stack:** Java 17 · Spring Boot 3.2 · MySQL 8 · RabbitMQ 3.13 · STOMP WebSocket · Docker Compose

## Architecture

```
Client (HTML/JS)
    │
    │ POST /api/orders          GET /api/orders
    ▼
Order API (port 8081)  ──── MySQL (port 3306)
    │
    │ Publish: order.created
    ▼
RabbitMQ (port 5672 | UI: 15672)
    │
    │ Consume: order.created
    ▼
Order Worker (port 8082) ── MySQL (shared)
    │
    │ Publish: order.status (PROCESSING → COMPLETED/FAILED)
    ▼
RabbitMQ
    │
    │ Consume: order.status
    ▼
Notification Service (port 8083)
    │
    │ Push via STOMP WebSocket (/topic/order-status)
    ▼
Client (realtime notification)
```

## Quick Start

### Prerequisites
- Docker Desktop (with Docker Compose)
- Port `3306`, `5672`, `15672`, `8081`, `8082`, `8083` available

### 1. Build & Run All Services

```bash
cd order-system
docker compose up --build
```

First run takes ~3-5 minutes (Maven downloads dependencies).

### 2. Open Client Demo

Open in browser:
```
order-system/client/index.html
```
(Double-click file, or serve with any HTTP server)

> **Note:** Client connects to `localhost:8081` (Order API) and `localhost:8083` (WebSocket).
> If the browser blocks mixed content, use a simple HTTP server:
> ```bash
> cd client && python -m http.server 8080
> # Then open http://localhost:8080
> ```

### 3. Test the Full Flow

1. Điền thông tin khách hàng và sản phẩm trong form
2. Nhấn **🚀 Đặt hàng**
3. Quan sát panel **Thông Báo Realtime** — bạn sẽ thấy:
   - `PROCESSING` (sau ~1 giây)
   - `COMPLETED` (sau ~3 giây)
4. Nhấn **🔄 Refresh** để xem trạng thái cập nhật trong bảng

---

## Service Details

| Service | Port | Description |
|---|---|---|
| Order API | 8081 | REST API tạo/đọc đơn hàng |
| Order Worker | 8082 | Xử lý đơn hàng từ RabbitMQ |
| Notification Service | 8083 | WebSocket push (STOMP/SockJS) |
| MySQL | 3306 | Database chung |
| RabbitMQ | 5672 / 15672 | Message broker + Management UI |

## RabbitMQ Queues

| Queue | Routing Key | Producer | Consumer |
|---|---|---|---|
| `order.created.queue` | `order.created` | Order API | Order Worker |
| `order.status.queue` | `order.status` | Order Worker | Notification Service |

Exchange: `order.exchange` (TopicExchange, durable)

## REST API Endpoints

```
POST   /orders               - Tạo đơn hàng mới (alias: /api/orders)
GET    /orders               - Lấy danh sách đơn hàng (alias: /api/orders)
GET    /orders/{id}          - Chi tiết đơn hàng theo ID (alias: /api/orders/{id})
GET    /orders/code/{code}   - Chi tiết theo mã đơn

GET    /orders/health        - Health check
```

### Create Order — Request Body
```json
{
  "customerName": "Nguyễn Văn A",
  "customerEmail": "nguyena@example.com",
  "notes": "Giao buổi sáng",
  "items": [
    { "productName": "Laptop Dell XPS", "quantity": 1, "unitPrice": 1299.99 },
    { "productName": "Chuột Logitech",  "quantity": 2, "unitPrice": 29.99  }
  ]
}
```

### WebSocket (STOMP / SignalR equivalent)
```
Endpoint:  ws://localhost:8083/ws  (with SockJS fallback)
Subscribe: /topic/order-status     (broadcast tất cả cập nhật)
           /topic/orders/{orderId} (theo dõi theo orderId)
           /topic/order/{code}     (theo dõi theo mã đơn)
Send:      /app/subscribe          (xác nhận broadcast)
           /app/subscribe/{orderId}(xác nhận theo dõi theo orderId)
```

## Order Status Flow

```
PENDING → PROCESSING → COMPLETED
                     ↘ FAILED
```

## Useful Commands

```bash
# View logs of a specific service
docker compose logs -f order-api
docker compose logs -f order-worker
docker compose logs -f notification-service

# Stop all services
docker compose down

# Stop and remove volumes (reset database)
docker compose down -v

# Restart a single service after code change
docker compose up --build order-api

# Access RabbitMQ Management UI
# http://localhost:15672  (guest / guest)

# Access MySQL
docker exec -it order-mysql mysql -u root -prootpassword orderdb
```

## Project Structure

```
order-system/
├── docker-compose.yml
├── init.sql
├── client/
│   └── index.html                  ← Demo UI
├── order-api/
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/orderapi/
│       ├── OrderApiApplication.java
│       ├── config/RabbitMQConfig.java
│       ├── controller/OrderController.java
│       ├── dto/{CreateOrderRequest, OrderResponse, OrderMessage}.java
│       ├── exception/GlobalExceptionHandler.java
│       ├── model/{Order, OrderItem}.java
│       ├── repository/OrderRepository.java
│       └── service/OrderService.java
├── order-worker/
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/orderworker/
│       ├── OrderWorkerApplication.java
│       ├── config/RabbitMQConfig.java
│       ├── controller/HealthController.java
│       ├── dto/{OrderMessage, StatusMessage}.java
│       ├── listener/OrderCreatedListener.java
│       ├── model/Order.java
│       └── repository/OrderRepository.java
└── notification-service/
    ├── Dockerfile
    ├── pom.xml
    └── src/main/java/com/notificationservice/
        ├── NotificationServiceApplication.java
        ├── config/{RabbitMQConfig, WebSocketConfig}.java
        ├── controller/NotificationController.java
        ├── dto/{StatusMessage, NotificationPayload}.java
        └── listener/OrderStatusListener.java
```
