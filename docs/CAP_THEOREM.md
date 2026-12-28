# Aplicación del Teorema CAP en el Sistema de Gestión de Productos

## ¿Qué implica el Teorema CAP en este proyecto?

En un sistema distribuido donde la API y la base de datos se comunican por red, siempre existe la posibilidad de que ocurra una caída o un corte de comunicación entre nodos (una partición de red). El Teorema CAP plantea que, cuando eso sucede, no es posible garantizar al 100% la consistencia y la disponibilidad al mismo tiempo: hay que decidir qué priorizar en cada caso.

En nuestro sistema de gestión de productos usamos Spring Boot conectado a MongoDB. Por su diseño, MongoDB prioriza la consistencia (modelo CP) cuando trabaja en un Replica Set, ya que solo un nodo primario acepta escrituras y replica los cambios a los nodos secundarios. Si el primario queda aislado, el resto del clúster elige un nuevo primario para evitar que dos nodos guarden versiones contradictorias de los mismos datos.

## Equilibrio entre consistencia y disponibilidad

No todas las operaciones sobre los productos tienen el mismo nivel de riesgo si los datos tardan unos milisegundos en sincronizarse. Por eso, la mejor forma de equilibrar el sistema es aplicar criterios distintos según el tipo de operación:

- **Escrituras (crear, actualizar y eliminar productos):** Aquí priorizamos la **consistencia (CP)**. Operaciones como validar que no existan nombres duplicados, cambiar un precio o modificar el stock no pueden hacerse con información desactualizada. En un entorno con varios nodos, estas operaciones deben ir al nodo primario y confirmarse en la mayoría del clúster (`w=majority`). Si la red falla y no se puede garantizar esa confirmación, es preferible rechazar la operación antes que guardar datos incorrectos o duplicados.

- **Lecturas del catálogo (consultar productos):** Aquí podemos priorizar la **disponibilidad (AP)** aceptando una consistencia eventual. Si un usuario está navegando el listado de productos y el nodo primario está caído o en proceso de elección, el sistema puede responder usando un nodo secundario (`secondaryPreferred`) o una caché temporal. Que un cambio de precio tarde unos milisegundos en reflejarse en el listado suele ser mucho menos grave que dejar el catálogo completamente caído.

## ¿Cómo sigue operando el sistema ante una partición de red?

Dependiendo de dónde ocurra el fallo, el comportamiento sería el siguiente:

1. **Si cae o se aísla el nodo primario de MongoDB:** Los nodos secundarios detectan la pérdida de conexión y eligen un nuevo primario en pocos segundos. Durante ese breve lapso, las lecturas del catálogo pueden continuar atendiéndose desde los secundarios disponibles, mientras que las escrituras se reintentan brevemente (`retryWrites`) o se detienen hasta tener un nuevo primario activo. El antiguo primario deja de aceptar escrituras para evitar conflictos.

2. **Si la API pierde conexión total con la base de datos:** No es seguro aceptar cambios ni devolver información inventada. En ese escenario, la aplicación corta la espera mediante timeouts definidos y responde de manera controlada con un código HTTP `503 Service Unavailable`, informando al cliente que el servicio no está disponible temporalmente para que pueda reintentar más tarde.

3. **Si hay retraso en la replicación entre nodos:** Un cliente que consulta el listado justo después de una actualización podría ver el valor anterior durante un instante. Si la operación necesita el dato más reciente al momento (por ejemplo, al editar un producto o confirmar una compra), se lee directamente del primario o se usa la respuesta que devolvió la propia escritura.

## Cómo lo reflejamos en el proyecto

Para llevar estos principios a la práctica sin afectar el funcionamiento actual con la base de datos local, dejamos dos ajustes concretos:

- **Manejo controlado de caídas de base de datos:** En `GlobalExceptionHandler` capturamos los errores de disponibilidad de MongoDB (`DataAccessResourceFailureException` y `TransientDataAccessResourceException`) para responder con `503 Service Unavailable` en lugar de un error genérico `500`.
- **Configuración lista para clúster:** Se dejó un perfil opcional en `application-cluster.yml` con los parámetros típicos de un Replica Set (`w=majority`, `retryWrites=true`, `retryReads=true`, `readPreference=secondaryPreferred` y timeouts de conexión), manteniendo `application.yml` sin cambios para desarrollo local.

A futuro, si el tráfico crece, este equilibrio se puede fortalecer agregando una caché de solo lectura (por ejemplo Redis) para mantener el catálogo disponible incluso ante caídas más largas de la base de datos, y control de versiones en los productos para evitar conflictos cuando dos usuarios actualizan el mismo registro al mismo tiempo.
