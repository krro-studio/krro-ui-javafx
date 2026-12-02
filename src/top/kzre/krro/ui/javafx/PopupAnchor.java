package top.kzre.krro.ui.javafx;

public final class PopupAnchor {
    public final double x;
    public final double y;
    public final double upperX;
    public final double upperY;

    public PopupAnchor(double x, double y, double upperX, double upperY) {
        this.x = x;
        this.y = y;
        this.upperX = upperX;
        this.upperY = upperY;
    }

    public boolean flipXP(){
        return Double.isNaN(upperX);
    }
    public boolean flipYP(){
        return Double.isNaN(upperY);
    }
}
