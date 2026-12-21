# Bike Date · Relacion (extension para Karoo)

Campo **Relacion** = dientes del plato / dientes del pinon (ej. 40x20 = 2.00).
Requisito: tener configurados los dientes de platos y pinones en el sensor de cambio del Karoo.

## Compilar SIN Android Studio (GitHub Actions)
1. Crea una cuenta en github.com (gratis) si no tienes.
2. Crea un repositorio nuevo (privado vale) y sube TODO el contenido de esta carpeta
   (boton "Add file -> Upload files", arrastrando las carpetas).
3. Pestana **Actions**: se lanza "Compilar APK" solo. Espera al tick verde (unos 5 min).
4. Entra en la ejecucion y descarga el artefacto **BikeDate-Relacion-apk** (zip con el .apk).

## Compilar CON Android Studio
Abrir esta carpeta en Android Studio -> Build -> Build APK(s).

## Instalar en el Karoo
Sideload del .apk (ver articulo "Companion App - Sideloading" de Hammerhead), o por USB con adb:
`adb install app-release.apk`
Despues: perfil -> pagina -> anadir campo -> Bike Date -> Relacion.

karoo-ext (c) SRAM LLC, Apache 2.0 (ver LICENSE-karoo-ext), incluido en /lib.
