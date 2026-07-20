# Skill: Firebase Logistics Optimization

## Contexto de uso
Aplicar en cualquier servicio, repositorio o controlador que interactúe con las lecturas y escrituras en la base de datos en tiempo real de Firebase para el seguimiento de camiones o recolectores.

## Reglas Obligatorias de Arquitectura
- **Desnormalización de Posiciones:** Prohibido almacenar el recorrido histórico en el mismo nodo que se consulta para ver la ubicación en vivo en el mapa de supervisión. La base de datos debe dividirse estrictamente en dos nodos independientes:
  1. `/live_status/{id_vehiculo}`: Nodo de lectura ligera que se **sobreescribe** constantemente con la última coordenada, velocidad y estado del vehículo.
  2. `/rutas_historial/{id_vehiculo}/{fecha}/{timestamp}`: Nodo donde únicamente se **anexan** los puntos de la ruta para auditoría y trazado posterior.
- **Filtro de Inmovilidad:** Evitar el envío innecesario de escrituras a la nube si el vehículo se encuentra inmóvil o en una parada prolongada. Implementar una validación de distancia mínima (ej. cambio mayor a 5-10 metros) o control por acelerómetro antes de disparar una petición de escritura a Firebase.
- **Pruebas en Local Emulator:** Por defecto, cualquier script de prueba o validación funcional del agente debe apuntar siempre al `Firebase Local Emulator Suite`. Prohibido ejecutar pruebas de estrés o escrituras masivas sobre la base de datos de producción o desarrollo en la nube.