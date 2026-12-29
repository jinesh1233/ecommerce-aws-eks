// Catalog service (Go, standard library only).
//
// Reads MySQL connection settings from env vars:
//
//	MYSQL_HOST (default: mysql), MYSQL_PORT (default: 3306),
//	MYSQL_USER, MYSQL_PASSWORD (from Kubernetes Secret), MYSQL_DB
//
// To keep the binary dependency-free (no external MySQL driver to
// download), this demo checks TCP reachability of MySQL and serves
// an in-memory product list. In production you would swap the
// in-memory store for database/sql + github.com/go-sql-driver/mysql
// using exactly the same env vars — the wiring (ConfigMap/Secret ->
// env) does not change. If MySQL is unreachable the service still
// starts and reports "mysql: disconnected" on /health.
package main

import (
	"encoding/json"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"time"
)

type Product struct {
	ID       int     `json:"id"`
	Name     string  `json:"name"`
	Price    float64 `json:"price"`
	Category string  `json:"category"`
}

var products = []Product{
	{ID: 1, Name: "Wireless Headphones", Price: 2999, Category: "Electronics"},
	{ID: 2, Name: "Mechanical Keyboard", Price: 4499, Category: "Electronics"},
	{ID: 3, Name: "Running Shoes", Price: 1999, Category: "Fashion"},
	{ID: 4, Name: "Cotton T-Shirt", Price: 799, Category: "Fashion"},
	{ID: 5, Name: "Steel Water Bottle", Price: 599, Category: "Home"},
}

func envOr(key, fallback string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return fallback
}

// mysqlStatus does a short TCP dial to MySQL to report reachability.
func mysqlStatus() string {
	addr := net.JoinHostPort(envOr("MYSQL_HOST", "mysql"), envOr("MYSQL_PORT", "3306"))
	conn, err := net.DialTimeout("tcp", addr, 2*time.Second)
	if err != nil {
		return "disconnected"
	}
	_ = conn.Close()
	return "connected"
}

func writeJSON(w http.ResponseWriter, status int, body interface{}) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(body)
}

func healthHandler(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]string{
		"status":    "UP",
		"service":   "catalog",
		"mysql":     mysqlStatus(),
		"mysqlHost": envOr("MYSQL_HOST", "mysql"),
		"mysqlDb":   envOr("MYSQL_DB", "catalog"),
	})
}

func productsHandler(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]interface{}{
		"products": products,
		"source":   "in-memory (swap for MySQL query in production)",
	})
}

func main() {
	port := envOr("PORT", "8080")
	mux := http.NewServeMux()
	mux.HandleFunc("/health", healthHandler)
	mux.HandleFunc("/api/catalog/health", healthHandler)
	mux.HandleFunc("/products", productsHandler)
	mux.HandleFunc("/api/catalog/products", productsHandler)
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusNotFound, map[string]string{"error": "not found", "path": r.URL.Path})
	})

	server := &http.Server{
		Addr:         ":" + port,
		Handler:      mux,
		ReadTimeout:  10 * time.Second,
		WriteTimeout: 10 * time.Second,
	}
	fmt.Printf("catalog service listening on :%s (mysql=%s:%s db=%s)\n",
		port, envOr("MYSQL_HOST", "mysql"), envOr("MYSQL_PORT", "3306"), envOr("MYSQL_DB", "catalog"))
	log.Fatal(server.ListenAndServe())
}
