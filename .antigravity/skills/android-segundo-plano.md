# Skill: Android Foreground Tracking Resilience

## Contexto de uso
Esta habilidad es obligatoria para cualquier tarea que implique escribir, modificar o auditar código de rastreo GPS, servicios en segundo plano o gestión del ciclo de vida de la aplicación nativa en Android.

## Reglas Obligatorias de Arquitectura
- **Servicios en Primer Plano:** Todo servicio de rastreo de ubicación en segundo plano debe implementarse estrictamente como un `Foreground Service` (utilizando el tipo de servicio `location`) y estar asociado a una notificación permanente en la barra de estado.
- **Gestión de Permisos Granulares:** Para Android 11 y superior, solicitar primero el permiso de ubicación en primer plano (`ACCESS_FINE_LOCATION`). Únicamente cuando este sea concedido, solicitar el permiso de ubicación en segundo plano (`ACCESS_BACKGROUND_LOCATION`).
- **Resistencia al Doze Mode:** El servicio de rastreo debe retornar la bandera `START_STICKY` en su método `onStartCommand` para asegurar que el sistema operativo intente recrearlo si es destruido por falta de memoria o por ahorro de batería.
- **Respaldo con WorkManager:** Implementar una tarea periódica utilizando `WorkManager` que actúe como "perro guardián" (*watchdog*), verificando cada cierto intervalo si el servicio de rastreo GPS sigue activo y reiniciándolo silenciosamente si fue destruido por restricciones del fabricante (OEM restrictions).
- **Eficiencia de Hilos:** Prohibido realizar operaciones de red o lecturas pesadas de base de datos de manera sincrónica dentro de los callbacks de actualización de ubicación del GPS. Todo procesamiento debe derivarse a hilos secundarios o corrutinas.
