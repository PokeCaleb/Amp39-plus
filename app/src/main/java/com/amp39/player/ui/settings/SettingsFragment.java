package com.amp39.player.ui.settings;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.amp39.player.R;
import com.amp39.player.databinding.FragmentSettingsBinding;
import com.amp39.player.ui.backup.BackupActivity;
import com.amp39.player.ui.common.AboutDialog;
import com.amp39.player.ui.common.SectionFragment;
import com.amp39.player.ui.common.ThemePickerDialog;
import com.amp39.player.ui.equalizer.EqualizerActivity;
import com.amp39.player.ui.folders.FoldersActivity;
import com.amp39.player.ui.theme.DynamicColorSource;

/** Sección Ajustes. */
public class SettingsFragment extends SectionFragment {

    private FragmentSettingsBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.cardEqualizer.setOnClickListener(v -> openScreen(EqualizerActivity.class));
        DynamicColorSource colors = DynamicColorSource.get(requireContext());
        binding.switchDynamicColors.setChecked(colors.isEnabled());
        binding.switchDynamicColors.setOnCheckedChangeListener(
                (button, checked) -> colors.setEnabled(checked));
        binding.cardTheme.setOnClickListener(v -> ThemePickerDialog.show(requireActivity()));
        binding.cardAbout.setOnClickListener(v -> AboutDialog.show(requireContext()));
        binding.cardFoldersDesc.setText(com.amp39.player.Features.DOWNLOADS
                ? R.string.settings_folders_desc : R.string.settings_folders_desc_play);
        binding.cardFolders.setOnClickListener(v -> openScreen(FoldersActivity.class));
        binding.cardBackup.setOnClickListener(v -> openScreen(BackupActivity.class));
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
