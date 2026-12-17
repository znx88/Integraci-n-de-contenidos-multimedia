package es.prometeo.pmdm.ud3.p5;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

import es.prometeo.pmdm.ud3.p5.databinding.ActivityMainBinding;

/**
 * Demo P5 · Procesar y convertir imágenes.
 * Cargar (recurso o selector de fotos) reduciendo tamaño, aplicar filtros con ColorMatrix,
 * rotar con Matrix y exportar a JPEG, PNG y WebP comparando tamaño y tiempo.
 */
public class MainActivity extends AppCompatActivity {

    private static final String TAG = "P5";

    // Cada fila calcula un canal (R, G, B, A) a partir de R, G, B, A y un desplazamiento
    private static final ColorMatrix SEPIA = new ColorMatrix(new float[]{
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f});
    private static final ColorMatrix INVERTIR = new ColorMatrix(new float[]{
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f});

    private ActivityMainBinding binding;
    private Bitmap original;
    private Bitmap actual;
    private boolean gris; private int brillo=0; private float contraste=1; private int grados=0;

    // Selector de fotos del sistema: no necesita ningún permiso de almacenamiento
    private final ActivityResultLauncher<PickVisualMediaRequest> elegirFoto =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) cargarDesdeUri(uri); else Log.d(TAG, "No se eligió ninguna foto");
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // Imagen de ejemplo incluida en res/drawable-nodpi (no se escala por densidad)
        mostrarNueva(BitmapFactory.decodeResource(getResources(), R.drawable.paisaje));

        binding.btnElegir.setOnClickListener(v -> elegirFoto.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build()));
        binding.btnOriginal.setOnClickListener(v -> {gris=false;brillo=0;contraste=1;grados=0;aplicar();});
        binding.btnGris.setVisibility(android.view.View.GONE);
        binding.btnSepia.setVisibility(android.view.View.GONE);
        binding.btnInvertir.setVisibility(android.view.View.GONE);
        // Controles independientes: cada cambio parte de la imagen original.
        android.widget.LinearLayout panel=new android.widget.LinearLayout(this);panel.setOrientation(1);
        android.widget.Switch sw=new android.widget.Switch(this);sw.setText("Escala de grises");panel.addView(sw);sw.setOnCheckedChangeListener((v,c)->{gris=c;aplicar();});
        agregarBarra(panel,"Brillo",200,100,p-> {brillo=p-100;aplicar();});
        agregarBarra(panel,"Contraste",200,100,p-> {contraste=p/100f;aplicar();});
        android.widget.ScrollView scroll=new android.widget.ScrollView(this);
        android.widget.LinearLayout todo=new android.widget.LinearLayout(this);todo.setOrientation(1);scroll.addView(todo);setContentView(scroll);todo.addView(panel);todo.addView(binding.getRoot());
        binding.btnRotar.setOnClickListener(v -> {grados=(grados+90)%360;aplicar();});
        binding.btnExportar.setOnClickListener(v -> exportar(actual));
    }

    private void agregarBarra(android.widget.LinearLayout panel,String nombre,int max,int inicial,java.util.function.IntConsumer accion){android.widget.TextView t=new android.widget.TextView(this);t.setText(nombre);panel.addView(t);android.widget.SeekBar bar=new android.widget.SeekBar(this);bar.setMax(max);bar.setProgress(inicial);panel.addView(bar);bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(android.widget.SeekBar b,int p,boolean u){if(u)accion.accept(p);}public void onStartTrackingTouch(android.widget.SeekBar b){}public void onStopTrackingTouch(android.widget.SeekBar b){}});}
    private void aplicar(){if(original==null)return;ColorMatrix m=new ColorMatrix();m.setSaturation(gris?0:1);float offset=brillo+128*(1-contraste);m.postConcat(new ColorMatrix(new float[]{contraste,0,0,0,offset,0,contraste,0,0,offset,0,0,contraste,0,offset,0,0,0,1,0}));mostrar(rotar(filtro(original,m),grados));}
    // ---- 1. Cargar sin agotar la memoria: primero se mide, luego se decodifica reducida ----
    private void cargarDesdeUri(Uri uri) {
        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, opciones);
        } catch (IOException e) {
            Log.e(TAG, "No se pudo leer la foto", e);
            return;
        }
        Log.d(TAG, "Original: " + opciones.outWidth + "x" + opciones.outHeight + " " + opciones.outMimeType);

        opciones.inSampleSize = muestreo(opciones.outWidth, opciones.outHeight, 1080);
        opciones.inJustDecodeBounds = false;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            Bitmap bmp = BitmapFactory.decodeStream(in, null, opciones);
            if (bmp != null) mostrarNueva(bmp);
        } catch (IOException e) {
            Log.e(TAG, "No se pudo decodificar la foto", e);
        }
    }

    /** Potencia de 2 que deja el lado mayor por debajo de max píxeles. */
    private static int muestreo(int ancho, int alto, int max) {
        int n = 1;
        while (Math.max(ancho, alto) / n >= max) n *= 2;
        Log.d(TAG,"inSampleSize="+n);
        return n;
    }

    // ---- 2. Procesar: filtros de color y transformaciones ----
    private static Bitmap filtro(Bitmap src, ColorMatrix matriz) {
        Bitmap salida = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Paint pincel = new Paint();
        pincel.setColorFilter(new ColorMatrixColorFilter(matriz));
        new Canvas(salida).drawBitmap(src, 0f, 0f, pincel);
        return salida;
    }

    private static Bitmap rotar(Bitmap src, float grados) {
        Matrix m = new Matrix();
        m.postRotate(grados);
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    // ---- 3. Convertir de formato: el mismo bitmap codificado de tres formas ----
    @SuppressWarnings("deprecation")
    private void exportar(Bitmap bmp) {
        Bitmap.CompressFormat webp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
        Bitmap.CompressFormat[] formatos = {Bitmap.CompressFormat.JPEG, Bitmap.CompressFormat.PNG, webp};
        String[] extensiones = {"jpg", "png", "webp"};
        int[] calidades = {80, 100, 80};               // PNG no tiene pérdida: ignora la calidad

        StringBuilder informe=new StringBuilder("Formato | calidad | KB | ms\n");
        for(int i=0;i<formatos.length;i++) for(int calidad:new int[]{50,80,100}){
            long inicio=SystemClock.elapsedRealtime();
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            bmp.compress(formatos[i],calidad,bytes);long ms=SystemClock.elapsedRealtime()-inicio;
            informe.append(extensiones[i]+" | "+calidad+" | "+bytes.size()/1024.0+" | "+ms+"\n");
            // MediaStore publica la imagen en Pictures/UD3 desde Android 10.
            if(Build.VERSION.SDK_INT>=29){android.content.ContentValues cv=new android.content.ContentValues();cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME,"UD3_"+System.currentTimeMillis()+"_"+calidad+"."+extensiones[i]);cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE,i==0?"image/jpeg":i==1?"image/png":"image/webp");cv.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,"Pictures/UD3");Uri uri=getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv);if(uri!=null)try(java.io.OutputStream out=getContentResolver().openOutputStream(uri)){bytes.writeTo(out);}catch(IOException e){getContentResolver().delete(uri,null,null);Log.e(TAG,"Error guardando",e);}}
        }
        if(Build.VERSION.SDK_INT<29)informe.append("Guardado en galería requiere Android 10 o superior.");
        binding.txtInfo.setText(informe.toString().trim());
        Log.d(TAG, informe.toString());
    }

    private void mostrarNueva(Bitmap bmp) {
        original = bmp;
        aplicar();
    }

    private void mostrar(Bitmap bmp) {
        actual = bmp;
        binding.img.setImageBitmap(bmp);
        binding.txtInfo.setText(getString(R.string.info, bmp.getWidth(), bmp.getHeight(), bmp.getByteCount() / 1024));
    }
}
