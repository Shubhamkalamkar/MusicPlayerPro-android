package com.shubham.musicplayerpro;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class LibraryGroupAdapter extends RecyclerView.Adapter<LibraryGroupAdapter.ViewHolder> {

    public interface GroupClickListener {
        void onGroupClicked(LibraryGroupModel group);
    }

    private final ArrayList<LibraryGroupModel> groups = new ArrayList<>();
    private final Context context;
    private final GroupClickListener listener;
    private final int thumbSizePx;

    public LibraryGroupAdapter(Context context, List<LibraryGroupModel> items, GroupClickListener listener) {
        this.context = context;
        this.listener = listener;
        this.thumbSizePx = (int) (48 * context.getResources().getDisplayMetrics().density);
        if (items != null) {
            this.groups.addAll(items);
        }
    }

    public void updateGroups(List<LibraryGroupModel> items) {
        groups.clear();
        if (items != null) {
            groups.addAll(items);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_library_group, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        LibraryGroupModel group = groups.get(position);
        holder.titleText.setText(group.getTitle());
        holder.subtitleText.setText(group.getSubtitle());

        if (group.getType() == LibraryGroupModel.TYPE_ALBUM && group.getSampleSong() != null) {
            holder.iconView.setPadding(0, 0, 0, 0);
            holder.iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            holder.iconView.clearColorFilter();
            AlbumArtLoader.loadAlbumArt(context, group.getSampleSong(), holder.iconView, thumbSizePx, R.drawable.ic_album);
        } else {
            int pad = (int) (11 * context.getResources().getDisplayMetrics().density);
            holder.iconView.setPadding(pad, pad, pad, pad);
            holder.iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            holder.iconView.setTag(null);
            int iconRes = group.getType() == LibraryGroupModel.TYPE_FOLDER
                    ? R.drawable.ic_folder
                    : R.drawable.ic_person;
            holder.iconView.setImageResource(iconRes);
            holder.iconView.setColorFilter(ContextCompat.getColor(context, R.color.accent_primary));
        }

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onGroupClicked(groups.get(pos));
            }
        });
    }

    @Override
    public int getItemCount() {
        return groups.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView iconView;
        TextView titleText;
        TextView subtitleText;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            iconView = itemView.findViewById(R.id.group_icon_view);
            titleText = itemView.findViewById(R.id.group_title_text);
            subtitleText = itemView.findViewById(R.id.group_subtitle_text);
        }
    }
}
