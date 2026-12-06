package android.graphics;

/** Host-only adapter: the production renderer writes the same ARGB array on Android. */
public final class Bitmap {
    public enum Config { ARGB_8888 }
    public final int[] pixels;
    public final int width,height;
    private Bitmap(int[] pixels,int width,int height) {
        this.pixels=pixels.clone(); this.width=width; this.height=height;
    }
    public static Bitmap createBitmap(int[] pixels,int width,int height,Config config) {
        if(pixels.length!=width*height)throw new IllegalArgumentException();
        return new Bitmap(pixels,width,height);
    }
}
