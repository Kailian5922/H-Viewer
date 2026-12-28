package ml.puredark.hviewer.ui.adapters;

import androidx.viewpager.widget.PagerAdapter;
import android.view.View;
import android.view.ViewGroup;

import java.util.List;

public class ViewPagerAdapter extends PagerAdapter {
    List<View> viewLists;
    List<String> titles;

    public ViewPagerAdapter(List<View> lists, List<String> titles) {
        viewLists = lists;
        this.titles = titles;
    }

    @Override
    public int getCount() {
        return viewLists.size();
    }

    @Override
    public boolean isViewFromObject(View view, Object object) {
        return view == object;
    }

    @Override
    public void destroyItem(ViewGroup container, int position, Object object) {
        // 按 object 移除而非 position：动态插入 tab 后 position 与旧 view 不再对应
        if (object instanceof View) {
            container.removeView((View) object);
        }
    }

    @Override
    public Object instantiateItem(ViewGroup container, int position) {
        View view = viewLists.get(position);
        if (view.getParent() != null) {
            ((ViewGroup) view.getParent()).removeView(view);
        }
        container.addView(view);
        return view;
    }

    @Override
    public CharSequence getPageTitle(int position) {
        return titles.get(position);
    }
}
