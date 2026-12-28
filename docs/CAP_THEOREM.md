# Aplicación del Teorema CAP en el Sistema de Gestión de Productos

## Decisión elegida: CP (Consistencia + Tolerancia al Particionamiento)

Después de analizar las reglas de negocio y la arquitectura actual del proyecto (Spring Boot con MongoDB), la decisión tomada para este sistema es aplicar un enfoque **CP**.

El motivo es directo: en un sistema de gestión de productos manejamos precios, inventario (stock) y nombres únicos. Si priorizáramos disponibilidad a toda costa (modelo AP) aceptando consistencia eventual, durante una partición de red podrían registrarse dos productos con el mismo nombre, venderse unidades que ya no existen en stock o sobrescribirse cambios de precio sin avisar. Por otro lado, el modelo CA no es realista en sistemas distribuidos porque los fallos de red entre la aplicación y la base de datos pueden ocurrir en cualquier momento.

Con una estrategia **CP**, si ocurre una partición de red o el nodo principal de MongoDB deja de responder, el sistema prefiere detener temporalmente las operaciones y responder de forma controlada antes que exponer o guardar información inconsistente. Además, esta decisión encaja de forma natural con MongoDB, que en un despliegue con Replica Set opera como CP: solo el nodo primario acepta escrituras y, si cae, el clúster elige un nuevo primario siempre que exista quórum.

## Cómo implementamos la estrategia CP en el código

Para que la decisión no se quede solo en teoría, implementamos tres mecanismos concretos en el proyecto:

1. **Configuración de consistencia y manejo de réplicas (`MongoConsistencyConfig`):**
   Configuramos el cliente de MongoDB para leer siempre desde el nodo primario (`ReadPreference.primary()`), evitando lecturas desactualizadas de réplicas atrasadas. En el entorno local (`application.yml`) las escrituras usan `acknowledged` para seguir funcionando con MongoDB standalone, mientras que en el perfil de clúster (`application-cluster.yml`) se exige confirmación de la mayoría de nodos (`w=majority` y `readConcern=majority`). También configuramos timeouts acotados de conexión y selección de servidor para no dejar peticiones colgadas si hay un corte de red.

2. **Resolución de conflictos de concurrencia (`@Version` en `Product`):**
   Agregamos control de concurrencia optimista mediante `@Version` en la entidad `Product` y expusimos el campo `version` en `ProductDTO`. Si dos usuarios o procesos intentan actualizar el mismo producto al mismo tiempo (o si alguien envía una versión desactualizada en un `PUT`), el sistema detecta el conflicto en lugar de pisar los cambios silenciosamente y responde con `409 Conflict` indicando que se consulte la versión más reciente.

3. **Tolerancia a fallos transitorios y sacrificio controlado de disponibilidad (`ConsistencyExecutor` y `GlobalExceptionHandler`):**
   Cuando ocurre una falla momentánea de red o una elección rápida de nodo primario (`TransientDataAccessResourceException`), `ConsistencyExecutor` realiza un número acotado de reintentos breves para absorber el micro-corte sin perder consistencia. Si la partición persiste o la base de datos queda inaccesible (`DataAccessResourceFailureException`), el sistema falla rápido y `GlobalExceptionHandler` devuelve `503 Service Unavailable`, dejando claro que el servicio no está disponible temporalmente.

## Trade-off asumido

Elegir CP significa aceptar que, ante una caída del nodo primario sin quórum o una pérdida de red hacia MongoDB, los usuarios recibirán temporalmente un error `503` y tendrán que reintentar. A cambio, garantizamos que todos los productos consultados y guardados respetan siempre las reglas del negocio: sin nombres duplicados, sin precios desactualizados y sin pérdida silenciosa de cambios en el inventario.
