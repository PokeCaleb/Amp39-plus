package com.amp39.player.ui.theme;

import android.view.View;

import com.amp39.player.ui.common.BaseActivity;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** Panel inferior que usa los mismos colores que la pantalla desde la que se abre. */
public class DynamicBottomSheet extends BottomSheetDialogFragment {

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() == null || !(getActivity() instanceof BaseActivity)) return;
        View sheet = getDialog().findViewById(com.google.android.material.R.id.design_bottom_sheet);
        DynamicTheme theme = ((BaseActivity) getActivity()).getDynamicTheme();
        if (sheet != null && theme != null) {
            sheet.setTag("sheet");
            theme.follow(sheet);
        }
    }
}
