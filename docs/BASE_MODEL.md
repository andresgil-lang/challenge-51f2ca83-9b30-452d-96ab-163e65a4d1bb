# Aplicación del Modelo BASE en el Sistema de Gestión de Productos

## ¿Por qué aplicar BASE junto con nuestra estrategia CP?

En la fase anterior definimos una estrategia CP para proteger las escrituras críticas del sistema (crear, actualizar y eliminar productos sin duplicados ni conflictos de stock). Sin embargo, en un sistema real no todas las operaciones necesitan el mismo nivel de rigidez en el instante exacto en que ocurren.

El modelo **BASE** (*Basically Available, Soft State, Eventual Consistency*) complementa muy bien esa base: mantenemos MongoDB como fuente de verdad consistente para las escrituras, mientras aplicamos principios BASE en las vistas de lectura del catálogo y en el resumen de inventario. Así logramos que el sistema siga siendo útil y rápido para quien consulta productos, incluso si hay fallos temporales o trabajo asíncrono en segundo plano.

## Cómo se refleja cada principio de BASE en el sistema

### 1. Básicamente Disponible (*Basically Available*)
Que el sistema sea básicamente disponible significa que puede seguir respondiendo consultas aunque una parte de la infraestructura falle temporalmente, incluso si la respuesta corresponde a una copia reciente y no al último milisegundo en base de datos.

En el código, implementamos una caché de respaldo en memoria (`ProductCatalogCache`). Cuando las lecturas (`GET /products` y `GET /products/{id}`) consultan MongoDB normalmente, actualizan esta caché. Si en algún momento MongoDB deja de responder por un corte de red o mantenimiento breve, en lugar de dejar al usuario sin catálogo, `ProductService` responde usando la última copia disponible en caché. De igual forma, el endpoint `GET /products/summary` responde directamente desde memoria sin bloquearse aunque la base de datos esté temporalmente caída.

### 2. Estado Suave (*Soft State*)
El estado suave implica que los datos almacenados en las capas derivadas (caché y proyecciones) no son permanentes ni inmutables: pueden cambiar o caducar con el paso del tiempo aunque el usuario no haga una nueva acción directa.

En nuestro sistema el estado suave se maneja de dos maneras:
- Cada entrada de `ProductCatalogCache` guarda la fecha de su última sincronización y tiene un tiempo de vida configurable (`app.base.cache-ttl-seconds`), venciendo automáticamente con el tiempo.
- `CatalogSummaryService` mantiene en memoria el resumen del catálogo (total de productos, stock acumulado y conteo por categoría) acompañado de un indicador de estado (`SOFT_STATE`, `CONVERGED` o `FALLBACK_SOFT_STATE`) y la marca de tiempo de su última sincronización (`lastSyncedAt`). Esto deja explícito que esa vista puede estar en transición antes de converger.

### 3. Consistencia Eventual (*Eventual Consistency*)
Con consistencia eventual aceptamos que, justo después de crear, editar o borrar un producto, las vistas secundarias puedan tardar unos instantes en reflejar el cambio, pero garantizamos que terminarán poniéndose al día automáticamente.

Para manejarla de forma ordenada en el diseño usamos dos mecanismos combinados:
- **Actualización asíncrona por eventos:** Cada vez que `ProductService` crea, modifica o elimina un producto en MongoDB, publica un evento `ProductChangedEvent`. `CatalogSummaryService` escucha ese evento en segundo plano (`@Async`) para recalcular los totales sin retrasar la respuesta del CRUD principal.
- **Reconciliación periódica:** Una tarea programada (`@Scheduled`, configurable mediante `app.base.reconciliation-interval-ms`) sincroniza periódicamente tanto el resumen del catálogo como la caché con los datos reales de MongoDB. Así, incluso si un evento asíncrono fallara durante una caída temporal de red, el sistema se corrige solo y converge al estado real en cuanto la base de datos vuelve a responder.

## Cómo convivimos con datos eventuales sin afectar el negocio

El punto clave está en separar qué puede ser eventual y qué no. Mostrar el listado del catálogo o un resumen por categorías con unos milisegundos de retraso es perfectamente aceptable y mejora la resiliencia y el rendimiento. En cambio, las operaciones que modifican datos (validar nombres duplicados, cambiar precios o actualizar stock con `@Version`) siguen validándose contra MongoDB. Con esta separación aprovechamos lo mejor del modelo BASE sin poner en riesgo la integridad del inventario.
