package com.xlythe.hex.fragment;

import static com.xlythe.hex.Settings.TAG;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.DragEvent;
import android.view.DragAndDropPermissions;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.xlythe.hex.AppExecutors;
import com.xlythe.hex.FileUtil;
import com.xlythe.hex.R;
import com.xlythe.hex.ReplayDocument;
import com.xlythe.hex.compat.Game;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/**
 * @author Will Harmon
 **/
public class HistoryFragment extends HexFragment {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private HistoryAdapter historyAdapter;

    private String exportFile;
    private final ActivityResultLauncher<String[]> openDocument = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::importReplay);
    private final ActivityResultLauncher<String> createDocument = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"), this::exportReplay);

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("exportFile", exportFile);
    }

    private void importReplay(Uri uri) {
        importReplay(uri, false, null);
    }

    private void importReplay(Uri uri, boolean play, @Nullable DragAndDropPermissions permissions) {
        if (uri == null) return;
        Context context = requireContext().getApplicationContext();
        AppExecutors.io().execute(() -> {
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                String replay = ReplayDocument.read(input);
                String name = UUID.randomUUID().toString();
                FileUtil.autoSaveGame(context, name, replay);
                mainHandler.post(() -> {
                    if (getView() == null) return;
                    if (play) showReplay(replay);
                    else bindFiles(getView());
                });
            } catch (IOException | RuntimeException error) {
                reportFileError(error);
            } finally {
                if (permissions != null) permissions.release();
            }
        });
    }

    private void exportReplay(Uri uri) {
        String file = exportFile;
        exportFile = null;
        if (uri == null || file == null) return;
        Context context = requireContext().getApplicationContext();
        AppExecutors.io().execute(() -> {
            try {
                byte[] replay = FileUtil.loadGameAsString(context, file).getBytes(StandardCharsets.UTF_8);
                try (OutputStream output = context.getContentResolver().openOutputStream(uri, "wt")) {
                    if (output == null) throw new IOException("No output stream");
                    output.write(replay);
                }
            } catch (IOException | RuntimeException error) {
                reportFileError(error);
            }
        });
    }

    private void reportFileError(Exception error) {
        Log.w(TAG, "Could not transfer replay", error);
        mainHandler.post(() -> {
            if (isAdded()) Toast.makeText(requireContext(), R.string.game_toast_failed, Toast.LENGTH_LONG).show();
        });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        super.onCreateView(inflater, container, savedInstanceState);
        View view = inflater.inflate(R.layout.fragment_history, container, false);
        int leftPadding = view.getPaddingLeft();
        int rightPadding = view.getPaddingRight();
        ViewCompat.setOnApplyWindowInsetsListener(view, (history, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            history.setPadding(leftPadding + safe.left, safe.top, rightPadding + safe.right, safe.bottom);
            return insets;
        });

        if (savedInstanceState != null) exportFile = savedInstanceState.getString("exportFile");
        View.OnClickListener importClick = v -> openDocument.launch(new String[]{"*/*"});
        view.findViewById(R.id.import_replay).setOnClickListener(importClick);
        view.findViewById(R.id.import_first_replay).setOnClickListener(importClick);
        view.setOnDragListener((target, event) -> {
            if (event.getAction() == DragEvent.ACTION_DRAG_STARTED)
                return event.getClipDescription() != null;
            if (event.getAction() != DragEvent.ACTION_DROP) return true;
            if (event.getClipData() == null || event.getClipData().getItemCount() != 1) return false;
            Uri uri = event.getClipData().getItemAt(0).getUri();
            if (uri == null || !"content".equals(uri.getScheme())) return false;
            importReplay(uri, true, requireActivity().requestDragAndDropPermissions(event));
            return true;
        });
        bindFiles(view);
        return view;
    }

    private void bindFiles(View view) {
        GridView games = view.findViewById(R.id.games);
        Item[] fileList = loadFileList();
        historyAdapter = new HistoryAdapter(
                requireContext().getApplicationContext(),
                fileList,
                mainHandler);
        games.setEmptyView(view.findViewById(R.id.empty_history));
        games.setAdapter(historyAdapter);
        view.findViewById(R.id.replay_actions).setVisibility(fileList.length == 0 ? View.GONE : View.VISIBLE);
        games.setOnItemClickListener((parent, v, position, id) -> openFile(fileList[position].file));

        View export = view.findViewById(R.id.export_replay);
        export.setEnabled(fileList.length > 0);
        export.setOnClickListener(v -> {
            String[] names = new String[fileList.length];
            for (int i = 0; i < fileList.length; i++) {
                names[i] = fileList[i].title == null ? fileList[i].file : fileList[i].title + " · " + fileList[i].date;
            }
            new AlertDialog.Builder(requireContext()).setTitle(R.string.export_replay)
                    .setItems(names, (dialog, index) -> {
                        exportFile = fileList[index].file;
                        createDocument.launch(exportFile);
                    }).show();
        });
    }

    @Override
    public void onDestroyView() {
        historyAdapter = null;
        super.onDestroyView();
    }

    @NonNull
    private Item[] loadFileList() {
        File folder = FileUtil.historyDirectory(requireContext());

        // Create the path if able.
        if (folder.mkdirs()) {
            Log.d(TAG, "Successfully made the directory for history");
        }

        Item[] items = new Item[0];
        if (folder.exists()) {
            FilenameFilter filter = (dir, filename) -> {
                File sel = new File(dir, filename);
                // Filters based on whether the file is hidden or not
                return sel.isFile()
                        && !sel.isHidden()
                        && filename.toLowerCase(Locale.ROOT).endsWith(".rhex");
            };

            String[] files = folder.list(filter);
            if (files != null) {
                items = new Item[files.length];
                for (int i = 0; i < files.length; i++) {
                    items[i] = new Item(files[i]);
                }
            }
        }

        Arrays.sort(items, (f1, f2) -> f2.file.compareTo(f1.file));
        return items;
    }

    private static class Item {
        @NonNull
        final String file;

        @Nullable
        String title;
        @Nullable
        String date;
        int team;

        @Nullable
        Game game;
        boolean loading;
        boolean loaded;

        Item(@NonNull String file) {
            this.file = file;
        }

        @UiThread
        synchronized void initialize(
                Context context,
                Handler mainHandler,
                Runnable onLoadedCallback) {
            if (loading || loaded) return;
            loading = true;
            AppExecutors.io().execute(() -> {
                Game game;
                try {
                    game = Game.load(FileUtil.loadGameAsString(context, file));
                } catch (IOException | RuntimeException error) {
                    Log.w(TAG, "Could not load replay " + file, error);
                    synchronized (this) {
                        loading = false;
                        loaded = true;
                        title = file;
                        date = "";
                    }
                    mainHandler.post(onLoadedCallback);
                    return;
                }

                int team = game.replayWinner();
                String title = context.getString(R.string.auto_saved_title, game.getPlayer1().getName(), game.getPlayer2().getName());
                String date = new SimpleDateFormat(
                        "MMM dd, yyyy", Locale.getDefault())
                        .format(new Date(game.getGameStart()));

                mainHandler.post(() -> {
                    synchronized (this) {
                        this.game = game;
                        this.team = team;
                        this.title = title;
                        this.date = date;
                        this.loading = false;
                        this.loaded = true;
                    }
                    onLoadedCallback.run();
                });
            });
        }
    }

    private void showReplay(String replay) {
        Bundle arguments = new Bundle();
        arguments.putString(GameFragment.GAME, replay);
        arguments.putBoolean(GameFragment.REPLAY, true);

        GameFragment gameFragment = new GameFragment();
        gameFragment.setArguments(arguments);
        swapFragment(gameFragment);
    }

    private void openFile(String fileName) {
        Context applicationContext = requireContext().getApplicationContext();
        AppExecutors.io().execute(() -> {
            try {
                String replay = FileUtil.loadGameAsString(applicationContext, fileName);
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    showReplay(replay);
                });
            } catch (IOException error) {
                Log.w(TAG, "Could not open replay " + fileName, error);
                mainHandler.post(() -> {
                    if (isAdded()) {
                        Toast.makeText(
                                requireContext(),
                                R.string.game_toast_failed,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    static class HistoryAdapter extends BaseAdapter {
        private final Context context;
        private final Item[] files;
        private final Handler mainHandler;

        HistoryAdapter(Context context, @NonNull Item[] files, Handler mainHandler) {
            this.context = context;
            this.files = files;
            this.mainHandler = mainHandler;
        }

        @Nullable
        public View getView(int position, @Nullable View convertView, ViewGroup parent) {
            final Item i = files[position];
            final View v = convertView != null ? convertView : View.inflate(context, R.layout.view_history_item, null);

            // Load up the game so we can get information
            if (i.title == null || i.date == null || i.team == 0) {
                i.initialize(context, mainHandler, this::notifyDataSetChanged);
            }

            TextView title = v.findViewById(R.id.title);
            TextView date = v.findViewById(R.id.date);

            title.setText(i.title);
            date.setText(i.date);

            if (i.team == 1) {
                v.setBackgroundResource(R.drawable.history_background_red);
            } else if (i.team == 2) {
                v.setBackgroundResource(R.drawable.history_background_blue);
            } else {
                v.setBackgroundResource(R.drawable.history_background_black);
            }

            return v;
        }

        @Override
        public int getCount() {
            return files.length;
        }

        @Override
        public Object getItem(int position) {
            return files[position];
        }

        @Override
        public long getItemId(int position) {
            return position;
        }
    }
}
