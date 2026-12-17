
package es.prometeo.pmdm.ud3.p4;

// ==========================================
// IMPORTACIONES
// ==========================================

import android.os.*;
import android.widget.*;
import android.view.*;

import androidx.appcompat.app.AppCompatActivity;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.*;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;


// ==========================================
// CLASE PRINCIPAL
// ==========================================

public class MainActivity extends AppCompatActivity {


    // ==========================================
    // 1. VARIABLES
    // ==========================================

    LinearLayout box;

    // Grabadora y reproductor
    MediaRecorder rec;
    MediaPlayer player;

    // Archivos de audio
    File current, last;

    // Tiempo de inicio
    long start;

    // Elementos de la interfaz
    TextView info, clock;

    ProgressBar meter;

    // Control de tiempo
    Handler h = new Handler(Looper.getMainLooper());


    // ==========================================
    // 2. CREAR LA INTERFAZ
    // ==========================================

    void ui() {

        box = new LinearLayout(this);

        box.setOrientation(1);

        box.setPadding(24, 40, 24, 24);

        ScrollView sc = new ScrollView(this);

        sc.addView(box);

        setContentView(sc);
    }


    // ==========================================
    // 3. MÉTODO PARA CREAR BOTONES
    // ==========================================

    Button boton(String t, Runnable r) {

        Button b = new Button(this);

        b.setText(t);

        box.addView(b);

        b.setOnClickListener(v -> r.run());

        return b;
    }


    // ==========================================
    // 4. MÉTODO PARA CREAR TEXTOS
    // ==========================================

    TextView texto(String t) {

        TextView v = new TextView(this);

        v.setText(t);

        box.addView(v);

        return v;
    }


    // ==========================================
    // 5. MÉTODO PARA CREAR BARRAS (SEEKBAR)
    // ==========================================

    SeekBar barra(int max, int valor, java.util.function.IntConsumer f) {

        SeekBar s = new SeekBar(this);

        s.setMax(max);

        s.setProgress(valor);

        box.addView(s);

        s.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {

                    public void onProgressChanged(
                            SeekBar b, int p, boolean u
                    ) {

                        if (u) f.accept(p);
                    }

                    public void onStartTrackingTouch(SeekBar b) {
                    }

                    public void onStopTrackingTouch(SeekBar b) {
                    }
                }
        );

        return s;
    }


    // ==========================================
    // 6. ACTUALIZAR TIEMPO Y NIVEL DE AUDIO
    // ==========================================

    // Consulta amplitud y tiempo cada 100 ms
    // mientras se graba.

    Runnable tick = new Runnable() {

        public void run() {

            if (rec != null) {

                clock.setText(
                        "Tiempo: "
                                + (SystemClock.elapsedRealtime() - start) / 1000
                                + " s"
                );

                meter.setProgress(rec.getMaxAmplitude());

                h.postDelayed(this, 100);
            }
        }
    };


    // ==========================================
    // 7. MÉTODO onCreate()
    // ==========================================

    public void onCreate(Bundle b) {

        super.onCreate(b);

        // CREAR INTERFAZ

        ui();


        // TÍTULO

        info = texto("Grabadora de notas de voz");


        // RELOJ

        clock = texto("0 s");


        // BARRA DE AMPLITUD

        meter = new ProgressBar(
                this,
                null,
                android.R.attr.progressBarStyleHorizontal
        );

        meter.setMax(32767);

        box.addView(meter);


        // ======================================
        // BOTÓN GRABAR
        // ======================================

        boton("Grabar", () -> {

            permission();
        });


        // ======================================
        // BOTÓN PARAR
        // ======================================

        boton("Parar", () -> {

            stop();
        });


        // ======================================
        // BOTÓN ESCUCHAR ÚLTIMA NOTA
        // ======================================

        boton("Escuchar última nota", () -> {

            listen();
        });


        // ======================================
        // BUSCAR GRABACIONES ANTERIORES
        // ======================================

        File[] files = getFilesDir().listFiles(
                (d, n) -> n.endsWith(".m4a")
        );

        if (files != null && files.length > 0) {

            Arrays.sort(
                    files,
                    Comparator.comparing(File::getName)
            );

            last = files[files.length - 1];
        }
    }


    // ==========================================
    // 8. SOLICITAR PERMISO DEL MICRÓFONO
    // ==========================================

    void permission() {

        if (rec != null) return;


        // COMPROBAR SI YA TENEMOS PERMISO

        if (checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED) {

            record();

        }

        // SI NECESITA EXPLICACIÓN DEL PERMISO

        else if (shouldShowRequestPermissionRationale(
                Manifest.permission.RECORD_AUDIO
        )) {

            new androidx.appcompat.app.AlertDialog.Builder(this)

                    .setMessage(
                            "El micrófono es necesario para grabar notas."
                    )

                    .setPositiveButton("Aceptar", (d, w) -> {

                        requestPermissions(
                                new String[]{
                                        Manifest.permission.RECORD_AUDIO
                                },
                                1
                        );
                    })

                    .setNegativeButton("Cancelar", null)

                    .show();

        }

        // SOLICITAR PERMISO DIRECTAMENTE

        else {

            requestPermissions(
                    new String[]{
                            Manifest.permission.RECORD_AUDIO
                    },
                    1
            );
        }
    }


    // ==========================================
    // 9. RECIBIR RESPUESTA DEL PERMISO
    // ==========================================

    public void onRequestPermissionsResult(
            int r,
            String[] p,
            int[] g
    ) {

        super.onRequestPermissionsResult(r, p, g);


        if (r == 1 &&
                g.length > 0 &&
                g[0] == PackageManager.PERMISSION_GRANTED) {

            record();

        } else {

            info.setText(
                    "Permiso denegado. Puedes activarlo en Ajustes."
            );
        }
    }


    // ==========================================
    // 10. INICIAR GRABACIÓN
    // ==========================================

    void record() {

        if (rec != null) return;


        // LIBERAR REPRODUCTOR SI ESTÁ ACTIVO

        releasePlayer();


        // CREAR NOMBRE DEL ARCHIVO

        current = new File(
                getFilesDir(),

                "nota_"
                        + new SimpleDateFormat(
                        "yyyyMMdd_HHmmss",
                        Locale.US
                ).format(new Date())
                        + ".m4a"
        );


        try {

            // CREAR GRABADORA

            rec = new MediaRecorder();


            // CONFIGURAR FUENTE DE AUDIO

            rec.setAudioSource(
                    MediaRecorder.AudioSource.MIC
            );


            // CONFIGURAR FORMATO

            rec.setOutputFormat(
                    MediaRecorder.OutputFormat.MPEG_4
            );


            // CONFIGURAR CÓDEC

            rec.setAudioEncoder(
                    MediaRecorder.AudioEncoder.AAC
            );


            // CONFIGURAR ARCHIVO DE SALIDA

            rec.setOutputFile(
                    current.getAbsolutePath()
            );


            // PREPARAR Y COMENZAR

            rec.prepare();

            rec.start();


            // GUARDAR HORA DE INICIO

            start = SystemClock.elapsedRealtime();


            // ACTUALIZAR TEXTO

            info.setText("Grabando…");


            // INICIAR ACTUALIZACIÓN

            h.post(tick);


        } catch (Exception e) {

            if (rec != null) {

                rec.release();
            }

            rec = null;

            current.delete();

            info.setText("No se pudo grabar");
        }
    }


    // ==========================================
    // 11. DETENER GRABACIÓN
    // ==========================================

    void stop() {

        if (rec == null) return;


        // DETENER ACTUALIZACIÓN

        h.removeCallbacks(tick);


        // COMPROBAR DURACIÓN MÍNIMA

        boolean ok =
                SystemClock.elapsedRealtime() - start >= 1000;


        // INTENTAR DETENER GRABACIÓN

        try {

            rec.stop();

        } catch (RuntimeException e) {

            ok = false;
        }


        // LIBERAR GRABADORA

        rec.release();

        rec = null;


        // REINICIAR BARRA

        meter.setProgress(0);


        // COMPROBAR SI LA GRABACIÓN ES VÁLIDA

        if (ok) {

            last = current;


            // MOSTRAR INFORMACIÓN DEL ARCHIVO

            info.setText(
                    last.getName()
                            + " · "
                            + last.length() / 1024
                            + " KB"
            );


            // MOSTRAR RUTA EN LOGCAT

            android.util.Log.d(
                    "E4",
                    last.getAbsolutePath()
            );

        } else {

            // ELIMINAR GRABACIÓN DEMASIADO CORTA

            current.delete();

            info.setText(
                    "Grabación corta descartada"
            );
        }
    }


    // ==========================================
    // 12. LIBERAR REPRODUCTOR
    // ==========================================

    void releasePlayer() {

        if (player != null) {

            player.release();

            player = null;
        }
    }


    // ==========================================
    // 13. ESCUCHAR ÚLTIMA NOTA
    // ==========================================

    void listen() {

        if (last == null || rec != null) return;


        // LIBERAR REPRODUCTOR ANTERIOR

        releasePlayer();


        try {

            // CREAR REPRODUCTOR

            player = new MediaPlayer();


            // CARGAR ARCHIVO

            player.setDataSource(
                    last.getAbsolutePath()
            );


            // PREPARAR REPRODUCCIÓN

            player.prepare();


            // INICIAR REPRODUCCIÓN

            player.start();


        } catch (Exception e) {

            releasePlayer();

            info.setText(
                    "No se pudo escuchar"
            );
        }
    }


    // ==========================================
    // 14. MÉTODO onStop()
    // ==========================================

    protected void onStop() {

        // DETENER GRABACIÓN SI ESTÁ ACTIVA

        stop();


        // LIBERAR REPRODUCTOR

        releasePlayer();


        super.onStop();
    }

}
