package com.audiora.player;

import android.widget.ImageView;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int BG = 0xff121215, PANEL = 0xff1c1c22, DARK = 0xff0a0a0c;
    private static final int GREEN = 0xff1db954, WHITE = 0xfff4f4f5, MUTED = 0xffa1a1aa;
    private final ArrayList<Song> songs = new ArrayList<>();
    private final ArrayList<Long> queue = new ArrayList<>();
    private final LinkedHashMap<String, Set<Long>> playlists = new LinkedHashMap<>();
    private final Set<Long> liked = new HashSet<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout screen, mainBody, nav;
    private TextView playerTitle, playerArtist;
    private SeekBar seekBar;
    private MediaPlayer player;
    private Song currentSong;
    private boolean prepared, seeking;
    private String tab = "Home", search = "";
    private EditText searchInput;

    private static class Song {
        boolean photo;int style;long id, duration;
        String title, artist, album;
        Uri uri;
        Song(long id, String title, String artist, String album, long duration, Uri uri) {
            this.id=id; this.title=title; this.artist=artist; this.album=album;
            this.duration=duration; this.uri=uri;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        loadSavedData();
        buildShell();
        screen.post(this::hideSystemBars);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                updatePlayerBar();
                handler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && screen != null) screen.post(this::hideSystemBars);
    }

    private boolean loading;
    private String status="Connecting to Audiora…";
    private final java.util.concurrent.ExecutorService network=java.util.concurrent.Executors.newSingleThreadExecutor();

    @Override protected void onStart(){
        super.onStart();
        activityCheck.run();
        loadSongs();
    }

    private void leaveAccount(){
        AccountActivity.prefs(this).edit().clear().commit();
        startActivity(new android.content.Intent(this,AccountActivity.class));
        finish();
    }
    private final Runnable activityCheck=new Runnable(){
        public void run(){
            String token=AccountActivity.prefs(MainActivity.this).getString("session","");
            network.execute(()->{
                try {AccountActivity.request("me",token);}
                catch(SecurityException e){runOnUiThread(()->{if(!isFinishing())leaveAccount();});}
                catch(Exception ignored){}
            });
            handler.postDelayed(this,3600000);
        }
    };
    @Override protected void onStop(){handler.removeCallbacks(activityCheck);super.onStop();}
    private volatile boolean checkedUpdate;
    private void checkUpdate(String host){
        if(checkedUpdate)return;
        checkedUpdate=true;
        try {
            javax.net.ssl.HttpsURLConnection link=(javax.net.ssl.HttpsURLConnection)new java.net.URL(host+"/release.json").openConnection();
            link.setConnectTimeout(4000);link.setReadTimeout(4000);link.setInstanceFollowRedirects(false);link.setUseCaches(false);
            try {
                if(link.getResponseCode()!=200)return;
                byte[] data=new byte[2048];int n=0;
                try(java.io.InputStream in=link.getInputStream()){
                    while(n<data.length){int read=in.read(data,n,data.length-n);if(read<0)break;n+=read;}
                }
                if(n==data.length)return;
                int latest=new JSONObject(new String(data,0,n,"UTF-8")).getInt("versionCode");
                if(latest<=getPackageManager().getPackageInfo(getPackageName(),0).versionCode)return;
                handler.post(()->{
                    if(isDestroyed()||isFinishing()||!hasWindowFocus()){checkedUpdate=false;return;}
                    new AlertDialog.Builder(this).setTitle("Audiora update available")
                        .setMessage("Download the latest APK, then open it to approve the update.")
                        .setNegativeButton("Later",null)
                        .setPositiveButton("Download",(dialog,which)->{
                            try{startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,Uri.parse(host+"/releases/Audiora-"+latest+".apk")));}
                            catch(android.content.ActivityNotFoundException e){Toast.makeText(this,"No browser available",Toast.LENGTH_LONG).show();}
                        }).show();
                });
            }finally{link.disconnect();}
        }catch(Exception ignored){checkedUpdate=false;}
    }

    private void loadSongs(){
        if(loading)return;
        loading=true;
        status="Loading music…";
        if(songs.isEmpty())renderScreen();
        network.execute(()->{
            ArrayList<Song> result=new ArrayList<>();
            String message=null;
            try{
                java.util.Properties config=new java.util.Properties();
                try(java.io.InputStream in=getAssets().open("catalog.properties")){config.load(in);}
                String host=config.getProperty("url","").trim();
                if(!host.matches("https://[a-z0-9-]+[.][a-z0-9-]+[.]workers[.]dev"))throw new IllegalArgumentException();
                network.execute(()->checkUpdate("https://audiora-updates.aryangupta15096.workers.dev"));
                int cursor=0;
                while(!Thread.currentThread().isInterrupted()){
                    java.net.URL url=new java.net.URL(host+"/tracks"+(cursor==0?"":"?before="+cursor));
                    javax.net.ssl.HttpsURLConnection c=(javax.net.ssl.HttpsURLConnection)url.openConnection();
                    c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);
                    c.setUseCaches(false);
                    try{
                        if(c.getResponseCode()!=200&&c.getResponseCode()!=206)throw new java.io.IOException();
                        StringBuilder body=new StringBuilder();
                        try(java.io.Reader in=new java.io.InputStreamReader(c.getInputStream(),"UTF-8")){
                            char[] b=new char[4096];int n;
                            while((n=in.read(b))!=-1){body.append(b,0,n);if(body.length()>1000000)throw new java.io.IOException();}
                        }
                        JSONArray page=new JSONArray(body.toString());
                        if(page.length()==0)break;
                        for(int i=0;i<page.length();i++){
                            JSONObject t=page.getJSONObject(i);
                            int id=t.getInt("id");
                            if(id<=0||(cursor!=0&&id>=cursor))throw new java.io.IOException();
                            cursor=id;
                            Song s=new Song(id,t.getString("title"),t.getString("artist"),t.optString("album",""),1000L*t.getInt("duration_seconds"),Uri.parse(host+"/audio/"+id));
                            s.photo=t.optInt("cover",0)>0;s.style=(id-1)%6;result.add(s);
                        }
                    }finally{c.disconnect();}
                }
            }catch(IllegalArgumentException e){message="The music library hasn’t been connected yet.";}
            catch(Exception e){message="Couldn’t load the music library. Check your connection and try again.";}
            final String error=message;
            handler.post(()->{
                if(isDestroyed())return;
                loading=false;
                if(error!=null){status=error;if(songs.isEmpty())renderScreen();else Toast.makeText(this,error,Toast.LENGTH_LONG).show();return;}
                status="No music has been published yet.";
                HashSet<Long> previous=new HashSet<>(), available=new HashSet<>();
                for(Song s:songs)previous.add(s.id);
                for(Song s:result)available.add(s.id);
                queue.retainAll(available);
                for(Song s:result)if(!previous.contains(s.id))queue.add(s.id);
                songs.clear();songs.addAll(result);
                if(currentSong!=null){
                    Song fresh=findSong(currentSong.id);
                    if(fresh==null||!fresh.uri.equals(currentSong.uri))releasePlayer();
                    currentSong=fresh;
                }
                renderScreen();
            });
        });
    }
    private Typeface medium,semi,bold,display;
    private ScrollView scroll;
    private HorizontalScrollView songStrip, artistStrip;
    private boolean resetScroll;
    private ImageView playButton,playerArt;
    private LinearLayout homeResults;
    private final int[][] colors={{0xff10b981,0xff0d9488,0xff0e7490},{0xff7c3aed,0xff9333ea,0xffc026d3},{0xfffbbf24,0xfff97316,0xffe11d48},{0xff0ea5e9,0xff2563eb,0xff4338ca},{0xffec4899,0xfff43f5e,0xffdc2626},{0xff84cc16,0xff059669,0xff115e59}};
    private final int[] glyph={R.drawable.song0,R.drawable.song1,R.drawable.song2,R.drawable.song3,R.drawable.song4,R.drawable.song5};
    private LinearLayout box(boolean vertical){
        LinearLayout b=new LinearLayout(this);
        b.setOrientation(vertical?1:0);b.setGravity(vertical?Gravity.START:Gravity.CENTER_VERTICAL);return b;
    }
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w>0?dp(w):w,h>0?dp(h):h);}
    private LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    private void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    private void gap(LinearLayout p,int y){p.addView(new View(this),lp(-1,y));}
    private GradientDrawable grad(int r,int... c){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,c);d.setCornerRadius(dp(r));return d;
    }
    private GradientDrawable edge(int color,int line,int r){GradientDrawable d=round(color,r);d.setStroke(dp(1),line);return d;}
    private ImageView icon(int id,int tint,int inset){
        ImageView i=new ImageView(this);i.setImageResource(id);i.setColorFilter(tint);pad(i,inset,inset);return i;
    }
    private TextView one(String s,int size,int color,boolean strong){
        TextView t=text(s,size,color,strong);t.setSingleLine();t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;
    }
    private Song selected(){return currentSong!=null?currentSong:songs.isEmpty()?null:songs.get(0);}
    private boolean playing(){return prepared&&player!=null&&player.isPlaying();}
    private int index(Song s){return s==null?0:s.style;}
    private final java.util.concurrent.ExecutorService pictures=java.util.concurrent.Executors.newFixedThreadPool(3);
    private final android.util.LruCache<Long,android.graphics.Bitmap> images=new android.util.LruCache<>(32);
    private void picture(ImageView view,Song song){
        if(song==null||!song.photo)return;
        view.setTag(song);
        view.setClipToOutline(true);
        android.graphics.Bitmap cached=images.get(song.id);
        if(cached!=null){display(view,cached);return;}
        pictures.execute(()->{
            try{
                android.graphics.Bitmap bitmap=images.get(song.id);
                if(bitmap==null){
                    javax.net.ssl.HttpsURLConnection link=(javax.net.ssl.HttpsURLConnection)new java.net.URL("https://audiora-studio.aryangupta15096.workers.dev/cover/"+song.id).openConnection();
                    link.setConnectTimeout(7000);link.setReadTimeout(8000);link.setInstanceFollowRedirects(false);
                    try(java.io.InputStream input=link.getInputStream()){
                        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();
                        options.inSampleSize=2;
                        bitmap=android.graphics.BitmapFactory.decodeStream(input,null,options);
                        if(bitmap==null)return;
                        images.put(song.id,bitmap);
                    }finally{link.disconnect();}
                }
                final android.graphics.Bitmap result=bitmap;
                handler.post(()->{if(!isDestroyed()&&view.getTag()==song)display(view,result);});
            }catch(Exception ignored){}
        });
    }
    private void display(ImageView v,android.graphics.Bitmap bitmap){v.clearColorFilter();v.setPadding(0,0,0,0);v.setScaleType(ImageView.ScaleType.CENTER_CROP);v.setImageBitmap(bitmap);}
    private void art(ImageView i,Song s){picture(i,s);if(s!=null&&s.photo&&images.get(s.id)!=null){display(i,images.get(s.id));return;}i.setImageResource(glyph[index(s)]);i.setBackground(grad(12,colors[index(s)]));}
    private void buildShell(){
        medium=Typeface.createFromAsset(getAssets(),"inter500.ttf");semi=Typeface.createFromAsset(getAssets(),"inter600.ttf");
        bold=Typeface.createFromAsset(getAssets(),"inter700.ttf");display=Typeface.createFromAsset(getAssets(),"jakarta800.ttf");
        screen=box(true);screen.setBackgroundColor(BG);setContentView(screen);
        LinearLayout header=box(false);header.setPadding(dp(20),dp(20),dp(20),dp(12));
        GradientDrawable glow=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff163224,BG});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);glow.setGradientCenter(.11f,0);glow.setGradientRadius(dp(176));header.setBackground(glow);
        screen.addView(header,lp(-1,72));
        ImageView logo=icon(R.drawable.logo,Color.BLACK,8);logo.setBackground(grad(12,GREEN,0xff059669));header.addView(logo,lp(36,36));
        TextView brand=text("Audiora",24,Color.WHITE,true);brand.setTypeface(display);brand.setPadding(dp(10),0,0,0);header.addView(brand,flex());
        FrameLayout bell=new FrameLayout(this);bell.setBackground(round(PANEL,30));bell.addView(icon(R.drawable.bell,0xffd4d4d8,10),new FrameLayout.LayoutParams(-1,-1));
        View dot=new View(this);dot.setBackground(round(GREEN,4));FrameLayout.LayoutParams dl=new FrameLayout.LayoutParams(dp(8),dp(8));dl.leftMargin=dp(22);dl.topMargin=dp(8);bell.addView(dot,dl);
        bell.setContentDescription("Notifications");bell.setOnClickListener(v->Toast.makeText(this,"All caught up!",0).show());header.addView(bell,lp(40,40));
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        mainBody=box(true);mainBody.setPadding(dp(20),dp(8),dp(20),dp(24));mainBody.setClipChildren(false);mainBody.setClipToPadding(false);scroll.addView(mainBody);
        buildPlayerBar();nav=box(false);nav.setBackgroundColor(DARK);pad(nav,4,0);screen.addView(nav,lp(-1,66));renderNav();renderScreen();
    }
    private void buildPlayerBar(){
        LinearLayout shell=box(true);shell.setBackgroundColor(PANEL);shell.setElevation(dp(8));screen.addView(shell,lp(-1,81));
        LinearLayout row=box(false);pad(row,16,0);shell.addView(row,lp(-1,64));
        playerArt=icon(R.drawable.song0,WHITE,12);art(playerArt,null);row.addView(playerArt,lp(44,44));
        LinearLayout names=box(true);pad(names,12,0);row.addView(names,flex());
        playerTitle=one("Choose a song",14,WHITE,true);playerArtist=one("Audiora Music",12,MUTED,false);names.addView(playerTitle);gap(names,2);names.addView(playerArtist);
        playButton=icon(R.drawable.play,Color.BLACK,10);playButton.setBackground(round(Color.WHITE,24));playButton.setContentDescription("Play or pause");playButton.setOnClickListener(v->togglePlay());row.addView(playButton,lp(40,40));
        seekBar=new SeekBar(this);pad(seekBar,0,0);seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(GREEN));seekBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x26ffffff));
        GradientDrawable knob=round(Color.WHITE,6);knob.setSize(dp(12),dp(12));seekBar.setThumb(knob);seekBar.getThumb().setAlpha(0);
        shell.addView(seekBar,lp(-1,17));seekBar.setContentDescription("Playback progress");
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){seeking=true;bar.getThumb().setAlpha(255);}
            public void onStopTrackingTouch(SeekBar bar){seeking=false;bar.getThumb().setAlpha(0);if(prepared)player.seekTo(bar.getProgress());}
            public void onProgressChanged(SeekBar bar,int p,boolean user){if(user&&!seeking&&prepared)player.seekTo(p);}
        });
    }
    private void renderNav(){
        nav.removeAllViews();String[] tabs={"Home","Library","Queue","Account"};int[] ids={R.drawable.home,R.drawable.library,R.drawable.queue,R.drawable.account};
        for(int i=0;i<4;i++){
            String target=tabs[i];boolean active=tab.equals(target);int color=active?GREEN:MUTED;
            LinearLayout item=box(true);item.setGravity(Gravity.CENTER);nav.addView(item,new LinearLayout.LayoutParams(0,-1,1));
            item.addView(icon(ids[i],color,0),lp(24,24));gap(item,4);item.addView(text(i==1?"Your Library":target,11,color,active),lp(-2,-2));
            item.setOnClickListener(v->open(target));
        }
    }
    private void open(String target){resetScroll=true;tab=target;renderNav();renderScreen();scroll.scrollTo(0,0);}
    private void renderScreen(){
        int sx=resetScroll||songStrip==null?0:songStrip.getScrollX();
        int ax=resetScroll||artistStrip==null?0:artistStrip.getScrollX();
        resetScroll=false;songStrip=null;artistStrip=null;
        scroll.setOnScrollChangeListener(null);
        mainBody.removeAllViews();updatePlayerBar();
        if(tab.equals("Home"))renderHome();else if(tab.equals("Queue"))renderQueue();else if(tab.equals("Library"))renderLibrary();else renderAccount();
        if(songStrip!=null)songStrip.post(()->{if(songStrip!=null)songStrip.scrollTo(sx,0);});
        if(artistStrip!=null)artistStrip.post(()->{if(artistStrip!=null)artistStrip.scrollTo(ax,0);});
    }

    private void renderHome(){
        LinearLayout field=box(false);field.setBackground(edge(0xff232326,0x15ffffff,12));pad(field,15,0);LinearLayout sticky=box(true);sticky.setBackgroundColor(BG);sticky.setElevation(dp(1));sticky.addView(field,lp(-1,46));gap(sticky,8);mainBody.addView(sticky,lp(-1,-2));
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->sticky.setTranslationY(y));
        field.addView(icon(R.drawable.magnify,MUTED,0),lp(18,18));
        searchInput=new EditText(this);searchInput.setSingleLine();searchInput.setTextSize(14);searchInput.setTypeface(medium);searchInput.setTextColor(WHITE);searchInput.setHintTextColor(MUTED);searchInput.setHint("What do you want to play?");searchInput.setBackground(null);pad(searchInput,11,0);searchInput.setText(search);field.addView(searchInput,flex());
        ImageView clear=icon(R.drawable.cross,MUTED,4);field.addView(clear,lp(24,24));clear.setVisibility(search.isEmpty()?8:0);clear.setOnClickListener(v->searchInput.setText(""));
        homeResults=box(true);homeResults.setClipChildren(false);mainBody.addView(homeResults,lp(-1,-2));
        searchInput.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){}
            public void onTextChanged(CharSequence s,int a,int b,int c){scroll.scrollTo(0,0);search=s.toString();clear.setVisibility(search.isEmpty()?8:0);renderHomeResults();}
        });renderHomeResults();
    }
    private LinearLayout rail(LinearLayout parent){
        HorizontalScrollView h=new HorizontalScrollView(this);h.setHorizontalScrollBarEnabled(false);h.setClipToPadding(false);pad(h,20,0);
        LinearLayout.LayoutParams p=lp(-1,-2);p.leftMargin=p.rightMargin=-dp(20);parent.addView(h,p);LinearLayout row=box(false);h.addView(row);return row;
    }
    private void card(LinearLayout row,Song song,boolean grid){
        boolean active=song==selected();LinearLayout c=box(true);pad(c,11,11);c.setBackground(edge(active?0xff24242c:0xff1a1a1f,active?0x991db954:0x0dffffff,16));
        LinearLayout.LayoutParams l=grid?flex():lp(148,-2);if(row.getChildCount()>0)l.leftMargin=dp(14);row.addView(c,l);
        FrameLayout cover=new FrameLayout(this){protected void onMeasure(int w,int h){super.onMeasure(w,MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w),MeasureSpec.EXACTLY));}};
        cover.setBackground(grad(12,colors[index(song)]));c.addView(cover,lp(-1,126));cover.addView(icon(glyph[index(song)],0xd9ffffff,0),new FrameLayout.LayoutParams(dp(40),dp(40),Gravity.CENTER));
        if(song.photo){ImageView photo=new ImageView(this);cover.setClipToOutline(true);cover.addView(photo,new FrameLayout.LayoutParams(-1,-1));picture(photo,song);}
        View b=active&&playing()?bars(Color.BLACK):icon(R.drawable.play,active?Color.BLACK:Color.WHITE,8);b.setBackground(round(active?GREEN:0x99000000,20));
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(32),dp(32),Gravity.BOTTOM|Gravity.RIGHT);p.rightMargin=p.bottomMargin=dp(8);cover.addView(b,p);
        gap(c,10);c.addView(one(song.title,14,active?GREEN:WHITE,true),lp(-1,20));gap(c,2);
        LinearLayout by=box(false);c.addView(by,lp(-1,17));by.addView(one(song.artist,11,MUTED,false),flex());by.addView(text(" "+duration(song.duration),10,0xff85858e,false));
        c.setOnClickListener(v->playSong(song));c.setOnLongClickListener(v->{songOptions(song);return true;});
    }
    private LinearLayout bars(int color){
        LinearLayout b=box(false);b.setGravity(Gravity.CENTER);
        for(int i=0;i<3;i++){View line=new View(this);line.setBackground(round(color,2));LinearLayout.LayoutParams p=lp(3,14);p.setMargins(dp(1),0,dp(1),0);b.addView(line,p);
            android.animation.ObjectAnimator anim=android.animation.ObjectAnimator.ofFloat(line,"scaleY",.3f,1f,.3f);anim.setDuration(650+i*120);anim.setRepeatCount(-1);
            line.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){if(playing())anim.start();}public void onViewDetachedFromWindow(View v){anim.cancel();}});
        }return b;
    }
    private String count(int n,String unit){return n+" "+unit+(n==1?"":"s");}
    private void renderHomeResults(){
        LinearLayout p=homeResults;p.removeAllViews();gap(p,24);
        if(songs.isEmpty()){empty(p,status);return;}
        String q=search.trim().toLowerCase(Locale.ROOT);boolean grid=!q.isEmpty();
        ArrayList<Song> hits=new ArrayList<>();java.util.LinkedHashSet<String> artists=new java.util.LinkedHashSet<>();
        for(Song s:songs){if((s.title+" "+s.artist+" "+s.album).toLowerCase(Locale.ROOT).contains(q))hits.add(s);if(s.artist.toLowerCase(Locale.ROOT).contains(q))artists.add(s.artist);}
        if(hits.isEmpty()){empty(p,"No matches found");return;}
        section(p,grid?"Songs":"Trending Songs",count(hits.size(),"track"));
        LinearLayout row=grid?null:rail(p);songStrip=grid?null:(HorizontalScrollView)row.getParent();
        for(int i=0;i<Math.min(100,hits.size());i++){
            if(grid&&i%2==0){row=box(false);p.addView(row,lp(-1,-2));gap(p,12);}
            card(row,hits.get(i),grid);
        }
        if(grid&&row.getChildCount()==1){LinearLayout.LayoutParams f=flex();f.leftMargin=dp(14);row.addView(new View(this),f);}
        if(grid&&hits.size()<songs.size()){
            section(p,"More Music","Recommended");int extra=0;
            for(Song song:songs){
                if(hits.contains(song))continue;
                if(extra%3==0){row=box(false);p.addView(row,lp(-1,-2));gap(p,10);}
                LinearLayout tile=box(true);LinearLayout.LayoutParams params=flex();if(extra%3!=0)params.leftMargin=dp(10);row.addView(tile,params);
                ImageView a=icon(glyph[index(song)],WHITE,0);a.setScaleType(ImageView.ScaleType.CENTER);art(a,song);tile.addView(a,lp(-1,100));gap(tile,5);
                tile.addView(one(song.title,12,WHITE,true));tile.addView(one(song.artist,10,MUTED,false));tile.setOnClickListener(v->playSong(song));if(++extra==6)break;
            }
            while(row.getChildCount()<3)row.addView(new View(this),flex());
        }
        if(!artists.isEmpty()){
            gap(p,8);section(p,grid?"Artists":"Popular Artists",count(artists.size(),"artist"));row=rail(p);artistStrip=(HorizontalScrollView)row.getParent();int i=0;
            int[][] rings={{0xff34d399,0xff0891b2},{0xffa855f7,0xffec4899},{0xfffbbf24,0xfff43f5e},{0xff3b82f6,0xff4f46e5},{0xfffb7185,0xfff97316},{0xff2dd4bf,0xff059669}};
            for(String name:artists){
                LinearLayout tile=box(true);tile.setGravity(Gravity.CENTER_HORIZONTAL);LinearLayout.LayoutParams l=lp(76,-2);if(i>0)l.leftMargin=dp(16);row.addView(tile,l);
                FrameLayout ring=new FrameLayout(this);ring.setBackground(grad(40,rings[i++%6]));pad(ring,2,2);tile.addView(ring,lp(72,72));TextView initials=text(initials(name),14,WHITE,true);initials.setBackground(round(BG,40));initials.setGravity(Gravity.CENTER);ring.addView(initials,new FrameLayout.LayoutParams(-1,-1));gap(tile,8);
                TextView n=one(name,11,0xffe4e4e7,false);n.setGravity(Gravity.CENTER);tile.addView(n,lp(-1,17));tile.setOnClickListener(v->{searchInput.setText(name);scroll.scrollTo(0,0);});if(i>=100)break;
            }
        }
        if(!grid){gap(p,8);section(p,"Up Next","See all");int n=0;for(long id:queue){Song s=findSong(id);if(s==null||s==selected())continue;songRow(p,s,false);if(++n==3)break;}}
    }

    private void renderQueue(){
        section(mainBody,"Queue",Math.max(0,queue.size()-(selected()==null?0:1))+" upcoming");
        if(selected()!=null){section(mainBody,"NOW PLAYING","");songRow(mainBody,selected(),false);}
        section(mainBody,"UP NEXT","");int n=0;
        for(long id:queue){Song song=findSong(id);if(song==null||song==selected())continue;songRow(mainBody,song,true);if(++n==100)break;}
        if(n==0)empty(mainBody,"Queue is empty. Tap any song on Home to play.");
    }
    private LinearLayout pair(LinearLayout parent,String title,String sub,View art,int size){
        LinearLayout row=panel(parent);pad(row,13,13);row.addView(art,lp(size,size));LinearLayout labels=box(true);pad(labels,14,0);row.addView(labels,flex());
        labels.addView(one(title,16,WHITE,true));gap(labels,3);labels.addView(one(sub,12,MUTED,false));return row;
    }
    private void renderLibrary(){
        section(mainBody,"Your Library",count(1+playlists.size(),"Playlist"));
        ImageView heart=icon(R.drawable.heart,Color.WHITE,14);heart.setBackground(grad(12,0xff6366f1,0xffa855f7,0xffec4899));
        pair(mainBody,"Liked Songs","Playlist • "+count(liked.size(),"song"),heart,56).setOnClickListener(v->showMembers("Liked Songs",liked));
        ImageView plus=icon(R.drawable.plus,WHITE,14);plus.setBackground(round(0xff24242b,12));
        LinearLayout add=pair(mainBody,"Create Playlist","Add a private collection",plus,56);
        GradientDrawable d=round(0xff161619,16);d.setStroke(dp(1),0x30ffffff,dp(5),dp(4));add.setBackground(d);add.setOnClickListener(v->form(add));
        section(mainBody,"MY PLAYLISTS",playlists.size()+" created");
        if(playlists.isEmpty())empty(mainBody,"No custom playlists yet. Tap “Create Playlist” above to make one.");
        int i=0;for(String name:playlists.keySet()){
            ImageView cover=icon(R.drawable.song0,WHITE,12);cover.setBackground(grad(12,colors[i++%6]));
            LinearLayout row=pair(mainBody,name,"Playlist • Private • "+count(playlists.get(name).size(),"song"),cover,48);
            row.addView(pill("Private"));row.setOnClickListener(v->showMembers(name,playlists.get(name)));row.setOnLongClickListener(v->{confirmDeletePlaylist(name);return true;});
        }
    }
    private void form(LinearLayout add){
        int at=mainBody.indexOfChild(add);mainBody.removeView(add);LinearLayout f=box(true);pad(f,16,16);f.setBackground(edge(PANEL,0x551db954,16));mainBody.addView(f,at,lp(-1,-2));
        LinearLayout top=box(false);f.addView(top);top.addView(text("New Playlist",14,WHITE,true),flex());TextView cancel=pill("Cancel");top.addView(cancel);cancel.setOnClickListener(v->renderScreen());
        gap(f,14);f.addView(text("PLAYLIST NAME",11,MUTED,true));gap(f,6);
        EditText input=new EditText(this);input.setSingleLine();input.setHint("e.g. Midnight Drive");input.setTextSize(14);input.setBackground(edge(BG,0x22ffffff,12));pad(input,14,0);f.addView(input,lp(-1,44));gap(f,14);
        TextView create=text("Create",14,Color.BLACK,true);create.setGravity(Gravity.CENTER);create.setBackground(round(GREEN,12));f.addView(create,lp(-1,42));create.setOnClickListener(v->{
            String name=input.getText().toString().trim();if(name.isEmpty()||playlists.containsKey(name)){input.setError("Choose a unique name");return;}
            playlists.put(name,new HashSet<>());saveData();((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(),0);renderScreen();
        });input.requestFocus();input.post(()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(input,0));
    }
    private TextView pill(String s){TextView t=text(s,11,GREEN,true);t.setBackground(round(0xff1b3025,20));pad(t,10,5);return t;}
    private void renderAccount(){
        android.content.SharedPreferences account=AccountActivity.prefs(this);
        String name=account.getString("name","Listener");
        FrameLayout avatar=new FrameLayout(this);
        TextView initial=text(name.isEmpty()?"♪":name.substring(0,1),24,Color.BLACK,true);
        initial.setGravity(Gravity.CENTER);initial.setBackground(round(GREEN,32));avatar.addView(initial);
        pair(mainBody,name,"Google account",avatar,64);
        String photo=account.getString("photo","");
        Uri photoUri=Uri.parse(photo);
        if ("https".equals(photoUri.getScheme()) && photoUri.getHost()!=null && photoUri.getHost().endsWith(".googleusercontent.com")) {
            pictures.execute(()->{
                try {
                    java.net.URLConnection conn=new java.net.URL(photo).openConnection();
                    conn.setConnectTimeout(5000);conn.setReadTimeout(5000);
                    try(java.io.InputStream input=conn.getInputStream()){
                        android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeStream(input);
                        if(bitmap!=null)runOnUiThread(()->{ImageView image=new ImageView(this);image.setImageBitmap(bitmap);avatar.addView(image);});
                    }
                }catch(Exception ignored){}
            });
        }
        Button logout=new Button(this);logout.setText("Sign out");mainBody.addView(logout);
        logout.setOnClickListener(v->{logout.setEnabled(false);network.execute(()->{
            try {
                AccountActivity.request("logout",account.getString("session",""));
                runOnUiThread(()->leaveAccount());
            }catch(Exception e){runOnUiThread(()->{logout.setEnabled(true);Toast.makeText(this,"Connect to the internet and try again.",Toast.LENGTH_SHORT).show();});}
        });});
    }
    private LinearLayout songRow(LinearLayout parent,Song song,boolean queued){
        boolean now=tab.equals("Queue")&&!queued;LinearLayout row=panel(parent);pad(row,now?14:10,now?14:10);
        if(now)row.setBackground(edge(PANEL,0x551db954,16));
        if(queued){
            TextView grip=text("⠿",19,MUTED,false);row.addView(grip,lp(28,44));grip.setGravity(Gravity.CENTER_VERTICAL);grip.setContentDescription("Drag to reorder");
            grip.setOnTouchListener(new View.OnTouchListener(){float start;public boolean onTouch(View v,android.view.MotionEvent e){
                switch(e.getActionMasked()){
                    case 0:start=e.getRawY();v.getParent().requestDisallowInterceptTouchEvent(true);row.setAlpha(.55f);break;
                    case 2:row.setTranslationY(e.getRawY()-start);break;
                    case 1:int from=queue.indexOf(song.id);int to=Math.max(0,Math.min(queue.size()-1,from+Math.round((e.getRawY()-start)/dp(74f))));
                        queue.remove(from);queue.add(to,song.id);renderScreen();break;
                    case 3:row.setTranslationY(0);row.setAlpha(1);break;
                }return true;}});
        }else if(!now){TextView number=text(String.valueOf(parent.getChildCount()-parent.indexOfChild(previewTitle)-1),12,MUTED,true);number.setGravity(Gravity.CENTER);row.addView(number,lp(30,40));}
        int sz=now?56:queued?44:40;ImageView cover=icon(R.drawable.song0,WHITE,(sz-(now?28:20))/2);art(cover,song);row.addView(cover,lp(sz,sz));
        LinearLayout names=box(true);pad(names,12,0);row.addView(names,flex());names.addView(one(song.title,14,now?GREEN:WHITE,now));gap(names,2);names.addView(one(song.artist+(queued?" • "+duration(song.duration):now?" • "+song.album:""),12,MUTED,false));
        if(queued){ImageView remove=icon(R.drawable.cross,MUTED,9);row.addView(remove,lp(34,34));remove.setOnClickListener(v->{queue.remove(Long.valueOf(song.id));renderScreen();});}
        else if(now)row.addView(bars(GREEN),lp(24,20));else row.addView(text(duration(song.duration),11,MUTED,false));
        row.setOnClickListener(v->playSong(song));row.setOnLongClickListener(v->{songOptions(song);return true;});return row;
    }
    private View previewTitle;
    private void section(LinearLayout p,String title,String count){
        boolean big=title.equals("Queue")||title.equals("Your Library"),small=title.equals(title.toUpperCase(Locale.ROOT));
        LinearLayout line=box(false);LinearLayout.LayoutParams l=lp(-1,big?32:small?16:28);l.topMargin=dp(big?0:small?18:28);l.bottomMargin=dp(big?20:small?10:14);p.addView(line,l);
        TextView t=text(title,big?24:small?11:18,small?MUTED:Color.WHITE,true);if(!small)t.setTypeface(bold);t.setLetterSpacing(small?.06f:-.02f);line.addView(t,flex());
        TextView label=big?pill(count):text(count,12,MUTED,false);line.addView(label);
        if(count.equals("See all")){previewTitle=line;label.setTextColor(GREEN);label.setOnClickListener(v->open("Queue"));}
    }

    private void showInfo() {
        new AlertDialog.Builder(this).setTitle("Audiora")
            .setMessage("Native Android music player. Music streams from Cloudflare. Likes and playlists stay on this device.")
            .setPositiveButton("OK",null).show();
    }

    private void showMembers(String name,Set<Long> members) {
        if (members==null) return;
        ArrayList<String> titles=new ArrayList<>();
        ArrayList<Song> entries=new ArrayList<>();
        for (Song song:songs) if (members.contains(song.id)) {titles.add(song.title+" — "+song.artist);entries.add(song);}
        if (entries.isEmpty()) {Toast.makeText(this,"Long press a song to add it here",Toast.LENGTH_LONG).show();return;}
        new AlertDialog.Builder(this).setTitle(name).setItems(titles.toArray(new String[0]),
            (d,index)->playSong(entries.get(index))).setPositiveButton("Close",null).show();
    }

    private void confirmDeletePlaylist(String name) {
        new AlertDialog.Builder(this).setTitle("Delete " + name + "?")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                playlists.remove(name);saveData();renderScreen();
            }).show();
    }

    private void songOptions(Song song) {
        ArrayList<String> options=new ArrayList<>();
        options.add(liked.contains(song.id)?"Remove from Liked Songs":"Add to Liked Songs");
        for (String name:playlists.keySet()) options.add("Add to " + name);
        new AlertDialog.Builder(this).setTitle(song.title)
            .setItems(options.toArray(new String[0]),(d,index)->{
                if (index==0) {
                    if (!liked.add(song.id)) liked.remove(song.id);
                } else {
                    String name=new ArrayList<>(playlists.keySet()).get(index-1);
                    playlists.get(name).add(song.id);
                    Toast.makeText(this,"Added to " + name,Toast.LENGTH_SHORT).show();
                }
                saveData();renderScreen();
            }).show();
    }


    private void playSong(Song song) {
        if (currentSong!=null && currentSong.id==song.id && player!=null) {togglePlay();return;}
        if(!queue.contains(song.id))queue.add(song.id);releasePlayer(); currentSong=song; prepared=false;
        playerTitle.setText(song.title);playerArtist.setText(song.artist);
        MediaPlayer next=new MediaPlayer();player=next;
        try {
            next.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            next.setDataSource(song.uri.toString());
            next.setOnPreparedListener(mp->{
                if (player!=mp) return;
                prepared=true;mp.start();renderScreen();
            });
            next.setOnCompletionListener(mp->playNext());
            next.setOnErrorListener((mp,what,extra)->{
                Toast.makeText(this,"Stream unavailable. Check your connection.",Toast.LENGTH_LONG).show();
                if (player==mp) {player=null;prepared=false;mp.release();renderScreen();}
                return true;
            });
            next.prepareAsync();
        } catch (Exception e) {
            releasePlayer();
            Toast.makeText(this,"Cannot open this audio file",Toast.LENGTH_LONG).show();
        }
        renderScreen();
    }

    private void togglePlay() {
        if (currentSong==null) {
            if (!songs.isEmpty()) playSong(songs.get(0));
            else Toast.makeText(this,"Choose a published track",Toast.LENGTH_SHORT).show();
            return;
        }
        if (player==null) {playSong(currentSong);return;}
        if (!prepared) return;
        if (player.isPlaying()) player.pause(); else player.start();
        renderScreen();
    }

    private void playNext() {
        if (currentSong==null || queue.isEmpty()) return;
        int at=queue.indexOf(currentSong.id);
        for (int step=1;step<=queue.size();step++) {
            Song song=findSong(queue.get((Math.max(at,0)+step)%queue.size()));
            if (song!=null && song.id!=currentSong.id) {playSong(song);return;}
        }
        if (player!=null && prepared) {player.seekTo(0);renderScreen();}
    }

    private Song findSong(long id) {for(Song song:songs) if(song.id==id)return song;return null;}
    private void releasePlayer() {if(player!=null){try{player.release();}catch(Exception ignored){}player=null;}prepared=false;}

    private void updatePlayerBar() {
        if (playerTitle==null) return;
        Song sel=selected();
        if(playerArt.getTag()!=sel){playerArt.setTag(sel);art(playerArt,sel);}
        playerTitle.setText(sel==null?"Choose a song":sel.title);playerArtist.setText(sel==null?"Audiora Music":sel.artist);
        playButton.setImageResource(playing()?R.drawable.pause:R.drawable.play);
        if (!seeking) {
            int max=currentSong==null?1000:(int)Math.min(Integer.MAX_VALUE,Math.max(1,currentSong.duration));
            if (prepared && player!=null) {
                try {max=Math.max(1,player.getDuration());seekBar.setMax(max);seekBar.setProgress(player.getCurrentPosition());}
                catch(Exception ignored){}
            } else {seekBar.setMax(max);seekBar.setProgress(0);}
        }
    }

    private android.content.SharedPreferences libraryPreferences(){
        String subject=AccountActivity.prefs(this).getString("subject","");
        android.content.SharedPreferences scoped=getSharedPreferences("library_"+subject,MODE_PRIVATE);
        android.content.SharedPreferences legacy=getPreferences(MODE_PRIVATE);
        if(!subject.isEmpty() && legacy.contains("streaming_library") && !scoped.contains("streaming_library")){
            if(scoped.edit().putString("streaming_library",legacy.getString("streaming_library","{}")).commit())
                legacy.edit().remove("streaming_library").commit();
        }
        return scoped;
    }
    private void loadSavedData() {
        try {
            JSONObject data=new JSONObject(libraryPreferences().getString("streaming_library","{}"));
            JSONArray likes=data.optJSONArray("liked");
            if (likes!=null) for(int i=0;i<likes.length();i++)liked.add(likes.optLong(i));
            JSONObject stored=data.optJSONObject("playlists");
            if (stored!=null) {
                java.util.Iterator<String> names=stored.keys();
                while(names.hasNext()) {
                    String name=names.next(); Set<Long> members=new HashSet<>();
                    JSONArray ids=stored.optJSONArray(name);
                    if(ids!=null)for(int i=0;i<ids.length();i++)members.add(ids.optLong(i));
                    playlists.put(name,members);
                }
            }
        } catch(Exception ignored) {}
    }

    private void saveData() {
        try {
            JSONObject data=new JSONObject(), stored=new JSONObject();
            JSONArray likes=new JSONArray();for(Long id:liked)likes.put(id);
            data.put("liked",likes);
            for(String name:playlists.keySet()) {
                JSONArray ids=new JSONArray();for(Long id:playlists.get(name))ids.put(id);
                stored.put(name,ids);
            }
            data.put("playlists",stored);
            libraryPreferences().edit().putString("streaming_library",data.toString()).apply();
        } catch(Exception ignored) {}
    }


    private void empty(LinearLayout parent,String message){
        TextView t=text(message,13,MUTED,false);t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16),dp(24),dp(16),dp(24));t.setBackground(round(PANEL,14));
        parent.addView(t,new LinearLayout.LayoutParams(-1,-2));
    }
    private void panelText(LinearLayout parent,String message){
        LinearLayout p=panel(parent);p.addView(text(message,13,WHITE,false));
    }
    private LinearLayout panel(LinearLayout parent){
        LinearLayout p=new LinearLayout(this);p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(dp(12),dp(10),dp(12),dp(10));p.setBackground(edge(0xff18181d,0x0dffffff,16));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(8);parent.addView(p,lp);return p;
    }
    private void action(LinearLayout parent,String label,Runnable run){
        TextView b=text(label,13,GREEN,true);b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14),dp(12),dp(14),dp(12));b.setBackground(round(PANEL,12));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(9);parent.addView(b,lp);b.setOnClickListener(v->run.run());
    }
    private TextView text(String value,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(bold?semi:medium);t.setIncludeFontPadding(false);return t;
    }
    private GradientDrawable round(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private int colorFor(long id){int[] palette={0xff126f50,0xff7043a1,0xffb56829,0xff265da4,0xffb44765,0xff317f7c};return palette[(int)Math.floorMod(id,palette.length)];}
    private String initials(String name){String[] p=name.trim().split("\\s+");return p.length>1?(p[0].substring(0,1)+p[1].substring(0,1)).toUpperCase(Locale.ROOT):name.substring(0,Math.min(2,name.length())).toUpperCase(Locale.ROOT);}
    private String duration(long millis){long sec=millis/1000;return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);}
    @Override protected void onDestroy(){pictures.shutdownNow();network.shutdownNow();releasePlayer();handler.removeCallbacksAndMessages(null);super.onDestroy();}
}