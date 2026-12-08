package cl.buenhogar.calculadora;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

public class FloatingService extends Service {
    private static final String AZUL = "#1F3A5F";
    private static final String VERDE = "#2E7D32";
    private static final String ROJO = "#C62828";
    private static final String GRIS = "#757575";

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout raiz, panel;
    private TextView burbuja, resultado;
    private GradientDrawable circulo;
    private EditText km, precio;
    private boolean abierto = false;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        iniciarPrimerPlano();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        crearVista();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        iniciarPrimerPlano();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (raiz != null) {
            try { wm.removeView(raiz); } catch (Exception ignored) { }
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void iniciarPrimerPlano() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder nb;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("flotante", "Calculadora flotante", NotificationManager.IMPORTANCE_LOW));
            nb = new Notification.Builder(this, "flotante");
        } else {
            nb = new Notification.Builder(this);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = nb.setContentTitle("Calculadora flotante activa")
                .setContentText("Toca para cambiar el mínimo por km")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(1, n);
            }
        } catch (Exception ignored) { }
    }

    private EditText casilla(String hint, int tipo, int accion) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(tipo);
        e.setImeOptions(accion);
        e.setTextSize(22);
        e.setTextColor(Color.BLACK);
        e.setHintTextColor(Color.GRAY);
        e.setSingleLine(true);
        return e;
    }

    private Button boton(String texto, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(texto);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(l);
        return b;
    }

    private void crearVista() {
        raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);

        burbuja = new TextView(this);
        burbuja.setText("$/km");
        burbuja.setTextColor(Color.WHITE);
        burbuja.setTypeface(Typeface.DEFAULT_BOLD);
        burbuja.setTextSize(14);
        burbuja.setGravity(Gravity.CENTER);
        circulo = new GradientDrawable();
        circulo.setShape(GradientDrawable.OVAL);
        circulo.setColor(Color.parseColor(AZUL));
        circulo.setStroke(dp(2), Color.WHITE);
        burbuja.setBackground(circulo);
        raiz.addView(burbuja, new LinearLayout.LayoutParams(dp(60), dp(60)));

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(Color.WHITE);
        fondo.setCornerRadius(dp(14));
        fondo.setStroke(dp(1), Color.parseColor("#BBBBBB"));
        panel.setBackground(fondo);

        km = casilla("KM", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, EditorInfo.IME_ACTION_NEXT);
        precio = casilla("PRECIO $", InputType.TYPE_CLASS_NUMBER, EditorInfo.IME_ACTION_DONE);
        panel.addView(km);
        panel.addView(precio);

        resultado = new TextView(this);
        resultado.setTextSize(17);
        resultado.setTypeface(Typeface.DEFAULT_BOLD);
        resultado.setTextColor(Color.WHITE);
        resultado.setGravity(Gravity.CENTER);
        resultado.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(6);
        panel.addView(resultado, rp);

        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fila.addView(boton("Borrar", v -> {
            km.setText("");
            precio.setText("");
            km.requestFocus();
        }), bp);
        fila.addView(boton("Achicar", v -> achicar()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fila.addView(boton("Cerrar", v -> stopSelf()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(fila);

        panel.setVisibility(View.GONE);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(240), ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(4);
        raiz.addView(panel, pp);

        TextWatcher w = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { calcular(); }
        };
        km.addTextChangedListener(w);
        precio.addTextChangedListener(w);
        calcular();

        int tipo = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                tipo,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(10);
        lp.y = dp(150);

        burbuja.setOnTouchListener(new View.OnTouchListener() {
            int x0, y0;
            float rx, ry;
            boolean movio;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = lp.x; y0 = lp.y; rx = e.getRawX(); ry = e.getRawY(); movio = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - rx);
                        int dy = (int) (e.getRawY() - ry);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) movio = true;
                        if (movio) {
                            lp.x = x0 + dx;
                            lp.y = y0 + dy;
                            wm.updateViewLayout(raiz, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!movio) {
                            if (abierto) achicar(); else abrir();
                        }
                        return true;
                }
                return false;
            }
        });

        wm.addView(raiz, lp);
    }

    private void abrir() {
        abierto = true;
        panel.setVisibility(View.VISIBLE);
        lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        wm.updateViewLayout(raiz, lp);
        km.requestFocus();
        km.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(km, InputMethodManager.SHOW_IMPLICIT);
        }, 200);
    }

    private void achicar() {
        abierto = false;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(raiz.getWindowToken(), 0);
        panel.setVisibility(View.GONE);
        lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        wm.updateViewLayout(raiz, lp);
    }

    private double numero(String s) {
        try { return Double.parseDouble(s); } catch (Exception e) { return 0; }
    }

    private String miles(long n) {
        return String.format(new Locale("es", "CL"), "%,d", n);
    }

    private void calcular() {
        int minimo = getSharedPreferences("ajustes", MODE_PRIVATE).getInt("minimo", 400);
        double k = numero(km.getText().toString().trim().replace(',', '.'));
        String p = precio.getText().toString().replaceAll("[^0-9]", "");
        double pr = p.isEmpty() || p.length() > 12 ? 0 : Double.parseDouble(p);

        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(10));
        if (k > 0 && pr > 0) {
            long porKm = Math.round(pr / k);
            boolean ok = porKm >= minimo;
            String color = ok ? VERDE : ROJO;
            g.setColor(Color.parseColor(color));
            circulo.setColor(Color.parseColor(color));
            burbuja.setText("$" + miles(porKm));
            resultado.setText((ok ? "✔ CONVIENE" : "✘ NO CONVIENE") + "\n$" + miles(porKm) + " por km (mín $" + miles(minimo) + ")");
        } else {
            g.setColor(Color.parseColor(GRIS));
            circulo.setColor(Color.parseColor(AZUL));
            burbuja.setText("$/km");
            resultado.setText("Escribe km y precio\nMínimo: $" + miles(minimo) + " por km");
        }
        resultado.setBackground(g);
    }
}
