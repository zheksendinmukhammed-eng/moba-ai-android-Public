package org.nushackers.Minicraft;

import com.mojang.ld22.Game;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;

public class MinicraftActivity extends Activity {
	/** Called when the activity is first created. */

	Game game;
	private PowerManager.WakeLock wakelock = null;
	private LinearLayout modPanel;
	private Button aiBtn, godBtn, speedBtn;

	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		requestWindowFeature(Window.FEATURE_NO_TITLE);

		setContentView(R.layout.main);

		GameView gv = (GameView)findViewById(R.id.gameView);

		DisplayMetrics metrics = new DisplayMetrics();
		getWindowManager().getDefaultDisplay().getMetrics(metrics);
		gv.setDimensions(metrics.widthPixels,metrics.heightPixels);

		game = gv.game;
		ControlPad pad = (ControlPad)findViewById(R.id.controlPad);

		pad.setJoystickListener(game.getInput());
		pad.setButton1Listener(game.getInput().atkListener);
		pad.setButton2Listener(game.getInput().menuListener);

		PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
		wakelock = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "Minicraft");
		wakelock.acquire();
		game.start();

		setupModMenu();
	}

	private void setupModMenu() {
		ViewGroup root = (ViewGroup) findViewById(android.R.id.content);

		Button modToggle = new Button(this);
		modToggle.setText("MOD");
		modToggle.setTextSize(13f);
		modToggle.setTypeface(Typeface.DEFAULT_BOLD);
		modToggle.setTextColor(Color.WHITE);
		GradientDrawable tg = new GradientDrawable();
		tg.setColor(Color.argb(210, 150, 40, 160));
		tg.setCornerRadius(18f);
		modToggle.setBackground(tg);
		android.widget.RelativeLayout.LayoutParams tp = new android.widget.RelativeLayout.LayoutParams(
				ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		tp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_RIGHT);
		tp.setMargins(0, 16, 16, 0);
		((ViewGroup) findViewById(R.id.gameView).getParent()).addView(modToggle, tp);

		modPanel = new LinearLayout(this);
		modPanel.setOrientation(LinearLayout.VERTICAL);
		GradientDrawable pg = new GradientDrawable();
		pg.setColor(Color.argb(215, 20, 22, 32));
		pg.setCornerRadius(20f);
		modPanel.setBackground(pg);
		modPanel.setPadding(16, 16, 16, 16);
		modPanel.setVisibility(View.GONE);

		aiBtn = modButton("🤖 ИИ-бот: ВЫКЛ", new View.OnClickListener() {
			public void onClick(View v) {
				game.ai.enabled = !game.ai.enabled;
				aiBtn.setText(game.ai.enabled ? "🤖 ИИ-бот: ВКЛ" : "🤖 ИИ-бот: ВЫКЛ");
				updateButtonBg(aiBtn, game.ai.enabled);
			}
		});
		godBtn = modButton("😇 Годмод: ВЫКЛ", new View.OnClickListener() {
			public void onClick(View v) {
				game.godMode = !game.godMode;
				godBtn.setText(game.godMode ? "😇 Годмод: ВКЛ" : "😇 Годмод: ВЫКЛ");
				updateButtonBg(godBtn, game.godMode);
			}
		});
		speedBtn = modButton("⏩ Скорость x1", new View.OnClickListener() {
			public void onClick(View v) {
				game.speedMult = game.speedMult == 1 ? 2 : (game.speedMult == 2 ? 4 : 1);
				speedBtn.setText("⏩ Скорость x" + game.speedMult);
			}
		});
		modPanel.addView(aiBtn);
		modPanel.addView(godBtn);
		modPanel.addView(speedBtn);
		modPanel.addView(modButton("🎁 Выдать вещи", new View.OnClickListener() {
			public void onClick(View v) { game.pendingKit = true; }
		}));
		modPanel.addView(modButton("☠ Убить мобов рядом", new View.OnClickListener() {
			public void onClick(View v) { game.pendingKill = true; }
		}));
		modPanel.addView(modButton("⬇ Телепорт вниз", new View.OnClickListener() {
			public void onClick(View v) { game.pendingTeleport = true; }
		}));

		android.widget.RelativeLayout.LayoutParams pp = new android.widget.RelativeLayout.LayoutParams(
				dp(210), ViewGroup.LayoutParams.WRAP_CONTENT);
		pp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_RIGHT);
		pp.setMargins(0, 60, 12, 0);
		((ViewGroup) findViewById(R.id.gameView).getParent()).addView(modPanel, pp);

		modToggle.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				modPanel.setVisibility(
						modPanel.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
			}
		});
	}

	private void updateButtonBg(Button b, boolean on) {
		GradientDrawable g = new GradientDrawable();
		g.setColor(on ? Color.argb(220, 30, 120, 70) : Color.argb(220, 45, 48, 62));
		g.setCornerRadius(16f);
		b.setBackground(g);
	}

	private Button modButton(String label, View.OnClickListener l) {
		Button b = new Button(this);
		b.setText(label);
		b.setAllCaps(false);
		b.setTextSize(13f);
		b.setTypeface(Typeface.DEFAULT_BOLD);
		b.setTextColor(Color.WHITE);
		b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
		b.setPadding(20, 8, 20, 8);
		GradientDrawable g = new GradientDrawable();
		g.setColor(Color.argb(220, 45, 48, 62));
		g.setCornerRadius(16f);
		b.setBackground(g);
		b.setOnClickListener(l);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
		lp.setMargins(0, 6, 0, 6);
		b.setLayoutParams(lp);
		return b;
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density);
	}

	@Override
	protected void onPause() {
		super.onPause();
		game.stop();
		if(wakelock != null && wakelock.isHeld())
			wakelock.release();
	}
}
