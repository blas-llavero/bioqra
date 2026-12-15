package com.blasllavero.bioqra;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Local PDF rendering with Android PdfRenderer, with bounded memory and pages. */
public final class ChallengePdfViewer {
    private ChallengePdfViewer(){}
    private static int dp(Activity a,int value){
        return Math.round(value*a.getResources().getDisplayMetrics().density);
    }
    public static void show(Activity activity,Uri uri,Uri tree,
                            AiPreferences.SavedResult result){
        LinearLayout layout=new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(activity,8),0,dp(activity,8),dp(activity,8));
        TextView label=new TextView(activity);
        label.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        label.setMinimumHeight(dp(activity,40));
        label.setGravity(Gravity.CENTER);label.setText(UiLanguage.tr(activity,"Loading PDF..."));
        layout.addView(label,new LinearLayout.LayoutParams(-1,-2));
        Button retry=new Button(activity);
        retry.setAllCaps(false);
        retry.setVisibility(android.view.View.GONE);
        layout.addView(retry,new LinearLayout.LayoutParams(-1,-2));
        ImageView image=new ImageView(activity);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setAdjustViewBounds(true);
        image.setBackgroundColor(Color.WHITE);
        ScrollView scroller=new ScrollView(activity);
        scroller.addView(image,new ScrollView.LayoutParams(-1,-2));
        layout.addView(scroller,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=new LinearLayout(activity);
        Button previous=new Button(activity);previous.setAllCaps(false);
        previous.setText(UiLanguage.tr(activity,"Previous"));
        Button next=new Button(activity);next.setAllCaps(false);
        next.setText(UiLanguage.tr(activity,"Next"));
        previous.setEnabled(false);next.setEnabled(false);
        actions.addView(previous,new LinearLayout.LayoutParams(0,dp(activity,54),1));
        actions.addView(next,new LinearLayout.LayoutParams(0,dp(activity,54),1));
        layout.addView(actions);
        Button projectFiles=new Button(activity);
        projectFiles.setAllCaps(false);
        projectFiles.setText(UiLanguage.tr(activity,"Project files"));
        projectFiles.setOnClickListener(v->ProjectEvidenceViewer.show(activity,result));
        layout.addView(projectFiles);

        AlertDialog dialog=new AlertDialog.Builder(activity)
            .setTitle(UiLanguage.tr(activity,"PDF preview"))
            .setView(layout).setPositiveButton(UiLanguage.tr(activity,"Close"),(d,w)->{})
            .create();
        ExecutorService executor=Executors.newSingleThreadExecutor();
        AtomicInteger version=new AtomicInteger(0);
        PdfNavigation navigation=new PdfNavigation();
        Bitmap[] visible={null};
        boolean[] closed={false};
        boolean[] evidenceLink={false};
        image.setOnTouchListener((v,event)->{
            if(!evidenceLink[0]||navigation.current()!=0||image.getDrawable()==null)return false;
            android.graphics.Matrix inverse=new android.graphics.Matrix();
            if(!image.getImageMatrix().invert(inverse))return false;
            float[] point={event.getX()-image.getPaddingLeft(),event.getY()-image.getPaddingTop()};
            inverse.mapPoints(point);
            android.graphics.Rect bounds=image.getDrawable().getBounds();
            if(bounds.width()==0||bounds.height()==0)return false;
            float x=(point[0]-bounds.left)*595f/bounds.width();
            float y=(point[1]-bounds.top)*842f/bounds.height();
            if(x<45||x>550||y<51||y>76)return false;
            if(event.getAction()==android.view.MotionEvent.ACTION_UP){
                image.performClick();
                ProjectEvidenceViewer.show(activity,result);
            }
            return true;
        });
        class Navigator {
            void updateButtons(){
                previous.setEnabled(navigation.previousEnabled());
                next.setEnabled(navigation.nextEnabled());
            }
            void openPage(int index){
                if(closed[0]||!navigation.begin(index))return;
                retry.setVisibility(android.view.View.GONE);
                int request=version.incrementAndGet();
                updateButtons();
                label.setText(UiLanguage.tr(activity,"Loading PDF..."));
                executor.execute(()->{
                    Bitmap rendered=null;
                    int pages=0;
                    Exception error=null;
                    try(ParcelFileDescriptor fd=SecurePdfAccess.open(activity,uri,tree,result);
                        PdfRenderer renderer=new PdfRenderer(fd)){
                        pages=renderer.getPageCount();
                        if(pages<1||pages>150||index>=pages)
                            throw new SecurityException("PDF page count exceeds the supported limit");
                        try(PdfRenderer.Page page=renderer.openPage(index)){
                            if(page.getWidth()<1||page.getHeight()<1)
                                throw new SecurityException("Invalid page dimensions");
                            double scale=Math.min(1.8,
                                Math.min(1100.0/page.getWidth(),1500.0/page.getHeight()));
                            int w=Math.max(1,(int)Math.round(page.getWidth()*scale));
                            int h=Math.max(1,(int)Math.round(page.getHeight()*scale));
                            if((long)w*h>2_000_000L)
                                throw new SecurityException("Page bitmap exceeds memory limit");
                            rendered=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                            rendered.eraseColor(Color.WHITE);
                            page.render(rendered,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        }
                    }catch(Exception ex){error=ex;}
                    boolean linked=false;
                    if(index==0 && error==null){
                        try(ParcelFileDescriptor fd=SecurePdfAccess.open(activity,uri,tree,result);
                            java.io.InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd);
                            com.tom_roush.pdfbox.pdmodel.PDDocument doc=
                                com.tom_roush.pdfbox.pdmodel.PDDocument.load(in)){
                            for(com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation annotation:
                                    doc.getPage(0).getAnnotations()){
                                if(annotation instanceof com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink){
                                    com.tom_roush.pdfbox.pdmodel.interactive.action.PDAction action=
                                        ((com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink)annotation).getAction();
                                    if(action instanceof com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
                                        && "bioqra://project/results".equals(((com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI)action).getURI())){
                                        linked=true;break;
                                    }
                                }
                            }
                        }catch(Exception ignored){}
                    }
                    final boolean hasEvidenceLink=linked;
                    final Bitmap output=rendered;
                    final Exception failure=error;
                    final int count=pages;
                    activity.runOnUiThread(()->{
                        if(closed[0]||!dialog.isShowing()||request!=version.get()){
                            if(output!=null)output.recycle();
                            return;
                        }
                        navigation.finish(index,count,failure);
                        updateButtons();
                        if(failure!=null){
                            String page=UiLanguage.tr(activity,"Page")+" "+(index+1);
                            String action=UiLanguage.tr(activity,"Retry")+" · "+page;
                            retry.setText(action);
                            retry.setOnClickListener(v->openPage(index));
                            retry.setVisibility(android.view.View.VISIBLE);
                            label.setText(UiLanguage.tr(activity,"Could not display PDF")+" · "+action);
                            if(output!=null)output.recycle();
                            return;
                        }
                        image.setImageBitmap(output);
                        Bitmap old=visible[0];visible[0]=output;
                        if(old!=null)old.recycle();
                        evidenceLink[0]=hasEvidenceLink;
                        label.setText(UiLanguage.tr(activity,"Page")+" "+(index+1)+" / "+count);
                        scroller.scrollTo(0,0);
                    });
                });
            }
        }
        Navigator navigator=new Navigator();
        previous.setOnClickListener(v->navigator.openPage(navigation.current()-1));
        next.setOnClickListener(v->navigator.openPage(navigation.current()+1));
        dialog.setOnDismissListener(d->{
            closed[0]=true;version.incrementAndGet();executor.shutdownNow();
            image.setImageDrawable(null);
            if(visible[0]!=null){visible[0].recycle();visible[0]=null;}
        });
        dialog.setOnShowListener(d->{
            if(dialog.getWindow()!=null)dialog.getWindow().setLayout(-1,
                (int)(activity.getResources().getDisplayMetrics().heightPixels*0.82));
            navigator.openPage(0);
        });
        dialog.show();
    }
}
