# Skill: Offline-First Street Sync

## Contexto de uso
Esta habilidad rige la arquitectura de la capa de red y la transmisión de datos satelitales en zonas con conectividad celular intermitente, rural o nula.

## Reglas Obligatorias de Arquitectura
- **Paradigma Offline-First:** Toda captura de coordenadas GPS o registro de evento de recolección debe guardarse en primera instancia en una caché local en disco (utilizando la persistencia local nativa de Firebase o una base de datos local ligera como Room/SQLite).
- **Sincronización por Lotes (*Batch Writes*):** Al detectar que el dispositivo recuperó la conexión 3G/4G, está estrictamente prohibido enviar las coordenadas acumuladas de forma individual y simultánea para evitar la saturación de la red y el bloqueo del hilo de red.
- **Transacciones Ordenadas:** Los puntos acumulados fuera de línea deben agruparse y transmitirse mediante escrituras por lotes (*batch writes*) o transacciones, respetando estrictamente el orden del `timestamp` original del GPS para que la reconstrucción del trazado en el mapa sea exacta.
- **Manejo de Errores y Reintentos:** Si un lote de datos falla al sincronizarse con la nube, el sistema debe conservar los datos localmente y aplicar una estrategia de reintento con retroceso exponencial (*exponential backoff*).