package com.example.aula3_segundoapp;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.Locale;
import android.Manifest;

public class MainActivity extends AppCompatActivity {
    //Componentes da Interface
    private TextView textoStatus;
    private EditText campoTexto;
    private Button botaoFalar,botaoOuvir,botaoLimpar,botaoConfiguracao;
    private Switch switchAutoOuvir;

    //Reconhecimento de fala (STT)
    private SpeechRecognizer reconhecedorDeFala; // MOTOR DE RECONHECIMENTO
    private Intent intentReconhecimento; // CONFIGURAÇÃO DO RECONHECIMENTO
    private boolean ouvindoAgora = false; // CONTROLE DE ESTADO

    //Sintese de fala (TTS)
    private TextToSpeech sintetizadorDeVoz; // MOTOR DO TTS

    // Valores padrão
    private float velocidadeVoz = 1.0f; // Taxa de velocidade
    private float tom = 1.0f; // Tom
    private Locale localizacao = Locale.getDefault();

    private SharedPreferences preferencias;

    //Códigos de permissão
    private static final int REQ_AUDIO = 1001; // CÓDIGO PARA PEDIR RECORD_AUDIO

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // 1) LIGAR AS VARIAVEIS JAVAS COM OS COMPONENTES XML
        textoStatus = findViewById(R.id.txtStatus);
        campoTexto = findViewById(R.id.editTextTexto);
        botaoFalar = findViewById(R.id.btnFalar);
        botaoOuvir = findViewById(R.id.btnOuvir);
        botaoLimpar = findViewById(R.id.btnLimpar);
        switchAutoOuvir = findViewById(R.id.switchAutoOuvir);
        botaoConfiguracao = findViewById(R.id.btnConfiguracao);

        // Inicializa SharedPreferences
        preferencias = getSharedPreferences("EcoVozPrefs", MODE_PRIVATE);
        carregarPreferencias(); // << INCREMENTADO: Salva as configurações de velocidade, tom e idioma

        // 2) INICIAR O TTS (texto -> fala)
        iniciarTTS();

        // 3) INICIAR O STT (fala -> texto)
        iniciarSTT();

        // 4) AÇÕES DOS BOTÕES
        botaoFalar.setOnClickListener(v -> {
            if (!ouvindoAgora){
                // SE NÃO ESTÁ OUVINDO, VERIFICAR A PERMISSÃO E COMEÇAR A OUVIR
                verificarPermissaoMicrofoneOuIniciar();
            }else {
                // SE JÁ ESTÁ OUVINDO, DEVE PARAR
               pararDeOuvir();
            }
        });

        botaoOuvir.setOnClickListener(v -> falarTextoDoCampo());
        botaoConfiguracao.setOnClickListener(v -> abrirConfiguracoes());
        botaoLimpar.setOnClickListener(v -> {
            campoTexto.setText("");
            atualizarStatus("Pronto");
        });

    }

    private void abrirConfiguracoes() {
        //CRIA CAIXA DE DIALOGO SEPARADO
        View dialogView = getLayoutInflater().inflate(R.layout.caixa_dialogo, null);

        Spinner spinnerIdiomas = dialogView.findViewById(R.id.spinnerIdiomas);
        SeekBar seekBarVelocidade = dialogView.findViewById(R.id.seekBarVelocidade);
        SeekBar seekBarTom = dialogView.findViewById(R.id.seekBarTom);
        Button btnTestar = dialogView.findViewById(R.id.btnTestarVoz);
        Button btnRestaurar = dialogView.findViewById(R.id.btnCancelar);

        // Exibe lista de idioma
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                new String[]{"Português (Brasil)", "Inglês (EUA)"});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerIdiomas.setAdapter(adapter);

        // Guarda o idioma que o usuário tinha escolhido antes.
        if (localizacao.equals(Locale.US)) spinnerIdiomas.setSelection(1);

        // carrega os valores atuais nas barras de velocidade e tom, já começa na na posição pré-definidas
        seekBarVelocidade.setProgress((int) (velocidadeVoz * 50));
        seekBarTom.setProgress((int) (tom * 50));

        AlertDialog dialog = new AlertDialog.Builder(this) // Cria a caixa de diálogo
                .setTitle("Configurações de Voz")                 // com spinner e barras (seekbar)
                .setView(dialogView)
                .setPositiveButton("Salvar", (d, which) -> {

                    // Decide qual idioma aplicar com base na posição
                    int pos = spinnerIdiomas.getSelectedItemPosition();
                    localizacao = (pos == 1) ? Locale.US : new Locale("pt", "BR");

                    // pega valores dos controles e atualiza velocidade e tom
                    velocidadeVoz = seekBarVelocidade.getProgress() / 50f;
                    tom = seekBarTom.getProgress() / 50f;

                    salvarPreferencias(); // <<grava novos valores, para que fiquem guardados mesmo se o app for fechado
                    aplicarConfiguracoesTTS(); // ajusta a voz com os novos valores.
                })
                .setNegativeButton("Cancelar", null) // cria botão cancelar no diálogo
                .create(); // finaliza a  configuração

        // Botão Testar Voz
        // faz o TTS falar o texto
        btnTestar.setOnClickListener(v -> {
            int pos = spinnerIdiomas.getSelectedItemPosition();
            Locale tempLocale = (pos == 1) ? Locale.US : new Locale("pt", "BR");
            float tempRate = seekBarVelocidade.getProgress() / 50f;
            float tempPitch = seekBarTom.getProgress() / 50f;

            sintetizadorDeVoz.setLanguage(tempLocale);
            sintetizadorDeVoz.setSpeechRate(tempRate);
            sintetizadorDeVoz.setPitch(tempPitch);
            sintetizadorDeVoz.speak(campoTexto.getText().toString(), TextToSpeech.QUEUE_FLUSH, null, "TESTE_VOZ");
        });

        // Botão Restaurar padrões. reseta configurações para valor inicial
        btnRestaurar.setOnClickListener(v -> {
            spinnerIdiomas.setSelection(0);
            seekBarVelocidade.setProgress(50);
            seekBarTom.setProgress(50);
        });

        dialog.show(); // Exibe a caixa de diálogo

    }

    //TTS - Texto para fala
    private void iniciarTTS() {
        sintetizadorDeVoz = new TextToSpeech(this,status -> {
            //TENTAR USAR O IDIOMA PADRÃO DO DISPOSITIVO
            int resultadoIdioma = sintetizadorDeVoz.setLanguage(Locale.getDefault());

            sintetizadorDeVoz.setSpeechRate(velocidadeVoz); // VELOCIDADE NORMAL
            sintetizadorDeVoz.setPitch(tom); //TOM NORMAL

            if(resultadoIdioma == TextToSpeech.LANG_MISSING_DATA || resultadoIdioma == TextToSpeech.LANG_NOT_SUPPORTED){
                mostrarToast("Idioma de TTS não suportado neste dispositivo");
            }else {
                mostrarToast("Falha ao iniciar o TTS.");
            }

        });

        //OUVINTE PARA ATUALIZAR OS DADOS QUANDO O TTS ESTIVER FALANDO/PARAR
        sintetizadorDeVoz.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                runOnUiThread(()->atualizarStatus("Pronto"));
            }

            @Override
            public void onDone(String utteranceId) {
                runOnUiThread(()->atualizarStatus("Falando..."));
            }

            @Override
            public void onError(String utteranceId) {
                runOnUiThread(()->atualizarStatus("Erro no TTS"));
            }
        });

    }

    private void  falarTextoDoCampo(){
        if (sintetizadorDeVoz == null){
            mostrarToast("TTS indisponível");
            return;
        }

        String texto = campoTexto.getText().toString().trim();
        if (texto.isEmpty()){
            mostrarToast("Nada para falar.");
            return;
        }

        // FALA O TEXTO. O ÚLTIMO PARÂMETRO É UM ID PARA O LISTENER SABER QUAL FALA TERMINOU.
        sintetizadorDeVoz.speak(texto,TextToSpeech.QUEUE_FLUSH, null, "FALA_ID_1");
    }

    // STT

    private void  iniciarSTT(){
        if (!SpeechRecognizer.isRecognitionAvailable(this)){
            mostrarToast("Reconhecimento de fala não disponível no momento.");
            return;
        }

        reconhecedorDeFala = SpeechRecognizer.createSpeechRecognizer(this);
        reconhecedorDeFala.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                atualizarStatus("Fale agora...");
            }

            @Override
            public void onBeginningOfSpeech() {
                atualizarStatus("Capturando...");
            }

            @Override
            public void onRmsChanged(float rmsdB) {

            }

            @Override
            public void onBufferReceived(byte[] buffer) {

            }

            @Override
            public void onEndOfSpeech() {
                atualizarStatus("Processando...");
            }

            @Override
            public void onError(int erro) {
                ouvindoAgora = false;
                botaoFalar.setText("Falar");
                atualizarStatus("Erro:"+ traduzirErroSTT(erro));
            }

            @Override
            public void onResults(Bundle resultados) {
                ouvindoAgora = false;
                botaoFalar.setText("Falar");
                ArrayList<String> lista = resultados.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);

                if (lista != null && !lista.isEmpty()){
                    // Pega o melhor resultado (posicções 0)
                    String textoReconhecido = lista.get(0);
                    campoTexto.setText(textoReconhecido);
                    campoTexto.setSelection(campoTexto.getText().length());
                    // setSelection
                    if (switchAutoOuvir.isChecked()){
                        falarTextoDoCampo();
                    }else {
                        atualizarStatus("Reconhecido");
                    }
                }else {
                    atualizarStatus("Sem Resultados");
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                ArrayList<String> parciais = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (parciais != null && !parciais.isEmpty()){
                    campoTexto.setText(parciais.get(0));
                    campoTexto.setSelection(campoTexto.getText().length());
                }
            }

            @Override
            public void onEvent(int eventType, Bundle params) {

            }
        });

        // CONFIGURAÇÃO DA INTENÇÃO PARA O RECONHECIMENTO (IDIOMAS LIVRE.PARCIAIS ATIVADAS)
        intentReconhecimento = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intentReconhecimento.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intentReconhecimento.putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault());
        intentReconhecimento.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
        intentReconhecimento.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
    }

    private void iniciarOuvir(){
        if (reconhecedorDeFala == null){
            mostrarToast("STT indisponível neste dispositivo.");
            return;
        }

        //Se estiver falando (TTS), parar para evitar sobreposição de áudio
        if (sintetizadorDeVoz != null){
            sintetizadorDeVoz.stop(); // TRANSFORMAR TEXTO E FALA
        }

        try {
            ouvindoAgora = true;
            botaoFalar.setText("Parar");
            atualizarStatus("Ouvindo...");
            reconhecedorDeFala.startListening(intentReconhecimento);

        }catch (Exception e){
            ouvindoAgora = false;
            botaoFalar.setText("Falar");
            atualizarStatus("Falha ao iniciar o reconhecimento");
        }
    }

    private void pararDeOuvir(){
        try {
            ouvindoAgora = false;
            reconhecedorDeFala.stopListening();

        }catch (Exception e){
            //Alguns aparelhos lançam exceções se não estiver ouvindo

        }finally {
            botaoFalar.setText("Falar");
            atualizarStatus("Pronto");
        }
    }

    private String traduzirErroSTT(int codigo){
        switch (codigo){
            case SpeechRecognizer.ERROR_AUDIO:return "Erro de áudio";
            case SpeechRecognizer.ERROR_CLIENT:return "Erro do client";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:return "Permissão insuficiente";
            case SpeechRecognizer.ERROR_NETWORK:return "Erro de rede";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:return "Tempo de rede esgotado";
            case SpeechRecognizer.ERROR_NO_MATCH:return "Sem correspondência";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:return "Reconhecedor ocupado";
            case SpeechRecognizer.ERROR_SERVER:return "Erro no servidor";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:return "Sem fala detectada";
            default: return "Erro desconhecido";
        }
    }

    private void verificarPermissaoMicrofoneOuIniciar(){
        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED){
            iniciarOuvir();
        }else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_AUDIO);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[]permissoes,
                                           @NonNull int[] resultados){
        super.onRequestPermissionsResult(requestCode,permissoes,resultados);
        if (resultados.length>0 && resultados[0] == PackageManager.PERMISSION_GRANTED){
            iniciarOuvir();
        }else {
            mostrarToast("Permissão de microfone negada.\n"+"Não da para te ouvir");
        }
    }

    //  Salva valores de Preferências de configurações
    private void salvarPreferencias() {
        SharedPreferences.Editor editor = preferencias.edit(); // Cria editor para permitir gravar valores dentro do SharedPreferences
        editor.putFloat("speechRate", velocidadeVoz);// Salva a velocidade
        editor.putFloat("pitch", tom);// Salva o tom da voz
        editor.putString("locale", localizacao.toString()); // salva o idioma
        editor.apply();
    }

    // carrega as preferências salvas e e aplica ao iniciar o app
    private void carregarPreferencias() {
        velocidadeVoz = preferencias.getFloat("speechRate", 1.0f);
        tom = preferencias.getFloat("pitch", 1.0f);

        String localeStr = preferencias.getString("locale", "pt_BR");
        if (localeStr.equals("en_US")) {
            localizacao = Locale.US;
        } else {
            localizacao = new Locale("pt", "BR");
        }
    }

    // garante que o TTS fale usando o idioma, velocidade e tom definidos pelo usuário anteriormente ou pelos valores padrão.
    private void aplicarConfiguracoesTTS() {
        if (sintetizadorDeVoz != null) {
            sintetizadorDeVoz.setLanguage(localizacao);
            sintetizadorDeVoz.setSpeechRate(velocidadeVoz);
            sintetizadorDeVoz.setPitch(tom);
        }
    }

    //UTILIDADES
    private void atualizarStatus(String msg){
        textoStatus.setText(msg);
    }

    private void mostrarToast(String msg){
        Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();
    }

    //CICLO DE VIDA: PARAR RECURSOS AO SAIR DA TELA
    @Override
    protected void onPause(){
        super.onPause();
        //if (ouvindoAgora) pararDeOuvir();
        if (sintetizadorDeVoz != null) sintetizadorDeVoz.stop();
    }

    @Override
    protected void onDestroy(){
        super.onDestroy();
        if (reconhecedorDeFala != null){
            reconhecedorDeFala.destroy();
            reconhecedorDeFala = null;
        }
        if (sintetizadorDeVoz != null){
            sintetizadorDeVoz.shutdown();
            sintetizadorDeVoz = null;
        }
    }

}