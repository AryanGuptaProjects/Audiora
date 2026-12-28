package com.audiora.player;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONObject;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class AccountActivity extends Activity {
    static final String HOST = "https://audiora-studio.aryangupta15096.workers.dev";
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("account", MODE_PRIVATE); }
    static JSONObject request(String path, String token) throws Exception {
        return request(path,token,"");
    }
    static JSONObject request(String path,String token,String proof) throws Exception {
        HttpsURLConnection conn = (HttpsURLConnection)new URL(HOST+"/auth/"+path).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            if (!proof.isEmpty()) conn.setRequestProperty("X-Audiora-Proof",proof);
            if (!token.isEmpty()) conn.setRequestProperty("Authorization","Bearer "+token);
            if (conn.getResponseCode()==401) throw new SecurityException();
            if (conn.getResponseCode()!=200) throw new IOException();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(),"UTF-8"))) {
                StringBuilder body = new StringBuilder();
                for (String line; (line=reader.readLine())!=null;) body.append(line);
                return new JSONObject(body.toString());
            }
        } finally {conn.disconnect();}
    }
    final ExecutorService io = Executors.newSingleThreadExecutor();
    TextView message;
    Button action;
    boolean busy;
    void runTask(Runnable task) {
        if (busy) return;
        busy=true; action.setEnabled(false);
        io.execute(()->{
            try {task.run();}
            finally {runOnUiThread(()->{busy=false;action.setEnabled(true);});}
        });
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        receive(getIntent());
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);layout.setGravity(Gravity.CENTER);
        int pad=(int)(24*getResources().getDisplayMetrics().density);
        layout.setPadding(pad,pad,pad,pad);layout.setBackgroundColor(0xff121215);
        TextView title=new TextView(this);title.setText("Audiora");title.setTextSize(32);title.setTextColor(0xff1db954);
        message=new TextView(this);message.setGravity(Gravity.CENTER);message.setPadding(0,pad,0,pad);
        message.setText("Sign in to listen. Audiora uses your Google name and photo for your profile and counts daily active listeners.");
        message.setTextColor(Color.WHITE);action=new Button(this);action.setText("Continue with Google");
        layout.addView(title);layout.addView(message);layout.addView(action);setContentView(layout);
        action.setOnClickListener(v->runTask(()->{
            try {
                JSONObject login=request("start","");
                prefs(this).edit().putString("poll",login.getString("poll")).remove("proof").commit();
                Uri url=Uri.parse(login.getString("url"));
                if (!"https".equals(url.getScheme()) || !"accounts.google.com".equals(url.getHost())) throw new IOException();
                runOnUiThread(()->{try {startActivity(new Intent(Intent.ACTION_VIEW,url));}catch(ActivityNotFoundException e){message.setText("A browser is required to sign in.");}});
            } catch(Exception e){notice("Could not start Google sign-in. Check your connection and try again.");}
        }));
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);receive(intent);}
    void receive(Intent intent){
        Uri link=intent.getData();
        if(link!=null && "https".equals(link.getScheme()) && "audiora-studio.aryangupta15096.workers.dev".equals(link.getHost()) && "/account/complete".equals(link.getPath()) && link.getFragment()!=null && link.getFragment().matches("[0-9a-f-]{72}"))
            prefs(this).edit().putString("proof",link.getFragment()).commit();
    }
    void notice(String text){runOnUiThread(()->message.setText(text));}
    @Override protected void onResume(){
        super.onResume();
        SharedPreferences p=prefs(this);
        if (p.getString("session","").isEmpty() && p.getString("poll","").isEmpty()) return;
        runTask(()->{
            try {
                String session=p.getString("session","");
                if(session.isEmpty()) {
                    JSONObject result=request("finish",p.getString("poll",""),p.getString("proof",""));
                    if (!result.has("session")) {notice("Sign-in was not completed. Tap Continue with Google to try again.");return;}
                    session=result.getString("session");
                    p.edit().putString("session",session).remove("poll").remove("proof").commit();
                }
                JSONObject profile=request("me",session);
                p.edit().putString("name",profile.getString("name")).putString("photo",profile.getString("photo")).putString("subject",profile.getString("subject")).commit();
                runOnUiThread(()->{if(!isDestroyed()&&!isFinishing()){startActivity(new Intent(this,MainActivity.class));finish();}});
            } catch(SecurityException e){p.edit().clear().commit();notice("Sign in to continue.");}
            catch(Exception e){notice("Could not connect. Reopen Audiora to retry, or sign in again.");}
        });
    }
    @Override protected void onDestroy(){io.shutdownNow();super.onDestroy();}
}
