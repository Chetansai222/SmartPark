# SmartPark – Intelligent Parking Slot Allocation System

A college-level **Java OOP** full-stack web application demonstrating **Abstraction, Inheritance, Encapsulation, Polymorphism, Strategy Design Pattern, Multithreading (`ScheduledExecutorService`), Exception Handling, and Java Collections Framework** with a modern dark navy & blue SaaS dashboard.

## Quick Start (Windows)
1. Double-click **`run.bat`** (automatically changes to the project folder, compiles, picks a free port if 8080 is busy or reuses an already-running SmartPark instance, waits until `/api/health` is reachable, and opens your browser), or run in terminal:
   ```powershell
   mkdir bin
   javac -cp "lib\*" -d bin src/*.java
   java -cp "bin;lib\*" SmartParkServer 8080
   ```
2. Open **http://localhost:8080** in your browser (or the port printed in the server console).

Built with standard Java (`com.sun.net.httpserver.HttpServer`), **JDBC + MySQL 8.0** (`lib/mysql-connector-j-8.4.0.jar`), and vanilla HTML/CSS/Canvas JS.

## MySQL JDBC Database Setup
1. Make sure **MySQL Server 8.0** is running.
2. Open **[`db.properties`](db.properties)** and set your MySQL username/password (`db.user`, `db.password`). You can also override settings via environment variables (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `DB_ENABLED`).
3. On startup, `DatabaseManager` automatically creates the `smartpark` database and all tables (`parking_settings`, `hourly_rates`, `parking_slots`, `vehicles`, `parking_sessions`, `payments`, `notifications`). You can also run [`schema.sql`](schema.sql) manually in MySQL Workbench if preferred.
4. If the tables are empty on first startup, SmartPark seeds the initial 24 slots, 6 active sample sessions, and 5 sample receipts into MySQL. On later restarts, it reloads persisted state directly from MySQL.
5. Check the live connection status anytime at **`http://localhost:8080/api/health`** (under `"database"`). If MySQL is unreachable, the server prints a warning and falls back to in-memory mode.

## Java OOP Architecture (`src/`)
| Class / Interface | OOP Principle Demonstrated |
|---|---|
| `Vehicle.java` | **Abstract class** with encapsulated common fields (`registrationNumber`, `ownerName`, `contactNumber`) |
| `Bike.java`, `Car.java`, `Truck.java` | **Inheritance & Polymorphism** overriding `getType()`, `getDefaultHourlyRate()`, `getSpaceFactor()` |
| `PricingStrategy.java` | **Interface** defining the **Strategy Design Pattern** contract |
| `StandardPricing.java`, `PeakHourPricing.java`, `WeekendPricing.java` | Concrete runtime-swappable pricing strategies (1.0x, 1.5x, 1.25x) |
| `ParkingSlot.java` | Encapsulated bay state with `synchronized` allocation preventing double-booking |
| `ParkingLot.java` | Manages slots using `LinkedHashMap` and auto-allocates by vehicle category |
| `ParkingSession.java` | Tracks entry/exit times, expiry, elapsed duration, and dynamic fee |
| `ParkingTimer.java` | **Java Multithreading** (`ScheduledExecutorService` daemon thread ticking every 1s to detect expiry) |
| `Payment.java` | Processes final fees and generates digital receipts |
| `ParkingManager.java` | Central controller orchestrating collections, sessions, pricing, notifications, and JDBC persistence |
| `DatabaseManager.java` | **JDBC + MySQL 8.0** persistence layer using `PreparedStatement`, transactions, and auto-schema setup |
| `ParkingException.java` | Custom domain exception handling mapped cleanly to HTTP status codes |
| `SmartParkServer.java` | Built-in Java HTTP server exposing REST API (`/api/*`) and serving the `web/` dashboard |

## Sample vs Live Data
On startup, SmartPark seeds realistic sample records (6 active sessions, 5 completed receipts) clearly tagged with a **`Sample`** badge. Any vehicle you register, park, or check out is tagged **`Live`**.
