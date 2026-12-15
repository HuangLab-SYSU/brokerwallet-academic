package com.example.brokerfi.main.menu;



import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Handler;
import android.util.DisplayMetrics;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import android.widget.Toast;

import androidx.constraintlayout.widget.ConstraintLayout;



import com.example.brokerfi.R;
import com.example.brokerfi.news.AboutActivity;
import com.example.brokerfi.brokerfi.AtvActivity;

import com.example.brokerfi.news.EmulatorActivity;
import com.example.brokerfi.main.MainActivity;
import com.example.brokerfi.news.NewsActivity;
import com.example.brokerfi.news.NotificationActivity;
import com.example.brokerfi.common.qrcode.Capture;
import com.example.brokerfi.receive.ReceiveActivity;

import com.example.brokerfi.account.SelectAccountActivity;
import com.example.brokerfi.account.SettingActivity;
import com.example.brokerfi.account.WelcomeBackActivity;
import com.example.brokerfi.core.util.UnitConverter;
import com.google.zxing.integration.android.IntentIntegrator;


public class NavigationHelper{
    private ImageView menu;
    private ImageView notice;
    private View action_bar;
    private Context context;

    private boolean isIcon1 = true;
    private boolean isPopupVisible = false;
    private View customView;
    private int action_bar_height;
    private View sendlist;
    private View receivelist;
    private View activitylist;
    private View setlist;
    private View scanlist;
    private View supportlist;
    private View about;
    private View locklist;
    private PopupWindow popupWindow;
    boolean hasExecuted = false;
    private boolean applyStatusBarMargin = true;
    private android.graphics.drawable.Drawable originalMenuDrawable;
    private int panelWidth;


    public NavigationHelper(ImageView menu, View action_bar, Context context, ImageView notificationBtn) {
        this(menu, action_bar, context, notificationBtn, true);
    }

    public NavigationHelper(ImageView menu, View action_bar, Context context,
                            ImageView notificationBtn, boolean applyStatusBarMargin) {
        this.menu = menu;
        this.action_bar = action_bar;
        this.context = context;
        this.notice = notificationBtn;
        this.applyStatusBarMargin = applyStatusBarMargin;
        this.originalMenuDrawable = menu.getDrawable();


        int status_bar_height = getStatusBarHeight(context);
        int marginTop = status_bar_height + UnitConverter.dpToSp(context,2);

        if (applyStatusBarMargin) {
            if (action_bar.getParent() instanceof RelativeLayout) {
                RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
                        RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT);
                params.setMargins(0, marginTop, 0, 0);
                this.action_bar.setLayoutParams(params);
            } else if (action_bar.getParent() instanceof LinearLayout) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                params.setMargins(0, marginTop, 0, 0);
                this.action_bar.setLayoutParams(params);
            } else if (action_bar.getParent() instanceof ConstraintLayout) {
                ConstraintLayout.LayoutParams params = new ConstraintLayout.LayoutParams(
                        ConstraintLayout.LayoutParams.MATCH_PARENT, ConstraintLayout.LayoutParams.WRAP_CONTENT);
                params.setMargins(0, marginTop, 0, 0);
                this.action_bar.setLayoutParams(params);
            }
        }

        customView = LayoutInflater.from(context).inflate(R.layout.menu, null);

        DisplayMetrics menuMetrics = context.getResources().getDisplayMetrics();
        panelWidth = Math.max(dp(context, 220),
                Math.min(dp(context, 320), (int) (menuMetrics.widthPixels * 0.56f)));
        View panel = customView.findViewById(R.id.menu_panel);
        ViewGroup.LayoutParams panelParams = panel.getLayoutParams();
        panelParams.width = panelWidth;
        panel.setLayoutParams(panelParams);

        this.action_bar.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {

            @Override
            public void onGlobalLayout() {
                if (!hasExecuted) {
                    action_bar_height = action_bar.getHeight();
                    popupWindow = new PopupWindow(customView,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT, true);
                    popupWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                    popupWindow.setOutsideTouchable(false);
                    popupWindow.setOnDismissListener(() -> {
                        isPopupVisible = false;
                        resetMenuIcon();
                    });
                    hasExecuted = true;
                }
            }
        });

        intCustomView();
        menu.setOnClickListener(view -> {
            if (isKeyboardShown()) {
                hideKeyboard();
                new Handler().postDelayed(() -> {
                    toggleMenuIcon();
                    togglePopupVisibility();
                }, 100);
            }else{
                toggleMenuIcon();
                togglePopupVisibility();

            }
        });

    }

    private void intCustomView() {
        setlist = customView.findViewById(R.id.setlist);
        scanlist = customView.findViewById(R.id.scanlist);
        supportlist = customView.findViewById(R.id.supportlist);
        about = customView.findViewById(R.id.about);
        locklist = customView.findViewById(R.id.locklist);

        customView.findViewById(R.id.menu_scrim).setOnClickListener(v -> hidePopup());
        customView.findViewById(R.id.menu_close).setOnClickListener(v -> hidePopup());

        scanlist.setOnClickListener(v -> {
            dismissNow();
            IntentIntegrator integrator = new IntentIntegrator((Activity) context);
            integrator.setPrompt("For flash use volume up key");
            integrator.setBeepEnabled(true);
            integrator.setOrientationLocked(true);
            integrator.setCaptureActivity(Capture.class);
            integrator.initiateScan();
        });

        setlist.setOnClickListener(v -> {
            dismissNow();
            context.startActivity(new Intent(context, SettingActivity.class));
        });
        locklist.setOnClickListener(v -> {
            dismissNow();
            context.startActivity(new Intent(context, WelcomeBackActivity.class));
        });
        supportlist.setOnClickListener(v -> {
            dismissNow();
            context.startActivity(new Intent(context, EmulatorActivity.class));
        });
        about.setOnClickListener(v -> {
            dismissNow();
            context.startActivity(new Intent(context, AboutActivity.class));
        });
        notice.setOnClickListener(v -> {
            dismissNow();
            context.startActivity(new Intent(context, NotificationActivity.class));
        });
    }






    private void toggleMenuIcon() {
        if (isIcon1) {
            menu.setImageResource(R.drawable.up_circle);
        } else {
            if (originalMenuDrawable != null) {
                menu.setImageDrawable(originalMenuDrawable);
            } else {
                menu.setImageResource(R.drawable.action_menu_30);
            }
        }
        isIcon1 = !isIcon1;
    }

    private void togglePopupVisibility() {
        if (!isPopupVisible) {
            showPopup();
        } else {
            hidePopup();
        }
    }

    private void showPopup() {
        if (popupWindow == null) {
            return;
        }
        View decor = ((Activity) context).getWindow().getDecorView();
        popupWindow.showAtLocation(decor, Gravity.NO_GRAVITY, 0, 0);

        View panel = customView.findViewById(R.id.menu_panel);
        View scrim = customView.findViewById(R.id.menu_scrim);
        panel.setTranslationX(panelWidth);
        scrim.setAlpha(0f);
        panel.animate().translationX(0f).setDuration(220L).start();
        scrim.animate().alpha(1f).setDuration(220L).start();
        isPopupVisible = true;
    }

    private void dismissNow() {
        isPopupVisible = false;
        resetMenuIcon();
        if (popupWindow != null && popupWindow.isShowing()) {
            popupWindow.dismiss();
        }
    }

    private void resetMenuIcon() {
        if (!isIcon1) {
            if (originalMenuDrawable != null) {
                menu.setImageDrawable(originalMenuDrawable);
            } else {
                menu.setImageResource(R.drawable.action_menu_30);
            }
            isIcon1 = true;
        }
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(menu.getWindowToken(), 0);
    }
    // Check if the input method is showing
    private boolean isKeyboardShown() {
        InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        return imm.isAcceptingText();
    }
    // Get the height of the top status bar.
    public static int getStatusBarHeight(Context context) {
        int result = 0;
        int resourceId = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = context.getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    // Check menu
    public boolean isPopupVisible() {
        return isPopupVisible;
    }

    //Hide
    public void hidePopup() {
        if (popupWindow == null || !popupWindow.isShowing()) {
            isPopupVisible = false;
            resetMenuIcon();
            return;
        }

        View panel = customView.findViewById(R.id.menu_panel);
        View scrim = customView.findViewById(R.id.menu_scrim);
        panel.animate().translationX(panelWidth).setDuration(180L).start();
        scrim.animate().alpha(0f).setDuration(180L).withEndAction(() -> {
            if (popupWindow != null && popupWindow.isShowing()) {
                popupWindow.dismiss();
            }
        }).start();

        isPopupVisible = false;
        resetMenuIcon();
    }



}
