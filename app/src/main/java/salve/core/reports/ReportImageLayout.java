package salve.core.reports;

/** Bounded, aspect-preserving placement of exactly one illustration on an A4 appendix. */
final class ReportImageLayout {
    static final int MAX_SIDE=2048;
    static final long MAX_PIXELS=2_097_152L;
    static final int PAGE_WIDTH=595,PAGE_HEIGHT=842,MARGIN=46;
    static final float IMAGE_TOP=174, IMAGE_BOTTOM=744;
    private ReportImageLayout(){}
    static boolean validDimensions(int width,int height){
        return width>0&&height>0&&width<=MAX_SIDE&&height<=MAX_SIDE&&(long)width*height<=MAX_PIXELS;
    }
    static final class Box{
        final float left,top,right,bottom;
        Box(float left,float top,float right,float bottom){this.left=left;this.top=top;this.right=right;this.bottom=bottom;}
        float width(){return right-left;}
        float height(){return bottom-top;}
    }
    static Box fit(int width,int height){
        if(!validDimensions(width,height))throw new IllegalArgumentException("dimensions");
        float availableWidth=PAGE_WIDTH-2f*MARGIN,availableHeight=IMAGE_BOTTOM-IMAGE_TOP;
        float scale=Math.min(availableWidth/width,availableHeight/height);
        float w=width*scale,h=height*scale;
        float x=MARGIN+(availableWidth-w)/2f,y=IMAGE_TOP+(availableHeight-h)/2f;
        return new Box(x,y,x+w,y+h);
    }
    static String caption(String text){
        if(text==null||text.trim().isEmpty()||text.length()>200||text.matches("(?s).*[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F].*"))
            throw new IllegalArgumentException("caption");
        return text.trim().replaceAll("\\s+"," ");
    }
    static void validateText(String text,int max){
        if(text==null||text.trim().isEmpty()||text.length()>max)throw new IllegalArgumentException("text bounds");
        for(int i=0;i<text.length();){
            int cp=text.codePointAt(i);i+=Character.charCount(cp);
            if((cp>=0xd800&&cp<=0xdfff)||(Character.isISOControl(cp)&&cp!='\n'&&cp!='\r'))throw new IllegalArgumentException("text controls");
        }
    }
}
