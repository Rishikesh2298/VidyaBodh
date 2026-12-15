package in.vidyabodh.app;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.style.*;
import java.util.regex.*;

final class StudyText {
    private static final Pattern TOKEN=Pattern.compile("(?s)\u0060\u0060\u0060[^\\n]*\\n(.*?)\u0060\u0060\u0060|\\*\\*(.+?)\\*\\*|\u0060([^\u0060]+)\u0060|(?m:^#{1,5} ([^\\n]+))");
    private static final Pattern KEYWORD=Pattern.compile("\\b(class|def|function|for|in|while|if|else|return|let|const|var|int|public|static|import|true|false|null|print)\\b");
    static CharSequence format(String input,StudyPalette palette) {
        SpannableStringBuilder out=new SpannableStringBuilder();
        Matcher token=TOKEN.matcher(input);
        int previous=0;
        while(token.find()) {
            out.append(math(input.substring(previous,token.start())));
            int start=out.length();
            boolean code=token.group(1)!=null || token.group(3)!=null;
            for(int i=1;i<=4;i++) if(token.group(i)!=null) out.append(code?token.group(i):math(token.group(i)));
            if(code) {
                out.setSpan(new TypefaceSpan("monospace"),start,out.length(),33);
                Matcher word=KEYWORD.matcher(out.subSequence(start,out.length()).toString());
                while(word.find()) out.setSpan(new ForegroundColorSpan(palette.accent),start+word.start(),start+word.end(),33);
            } else out.setSpan(new StyleSpan(Typeface.BOLD),start,out.length(),33);
            previous=token.end();
        }
        return out.append(math(input.substring(previous)));
    }
    private static String math(String text) {
        return text.replace("\\(","").replace("\\)","").replace("\\[","").replace("\\]","")
            .replace("\\times","×").replace("\\cdot","·").replace("\\pi","π").replace("\\theta","θ")
            .replace("\\Delta","Δ").replace("\\leq","≤").replace("\\geq","≥")
            .replaceAll("\\^2(?!\\d)","²").replaceAll("\\^3(?!\\d)","³").replace("^{2}","²").replace("^{3}","³")
            .replaceAll("\\\\frac\\{([^{}]+)\\}\\{([^{}]+)\\}","($1) / ($2)")
            .replaceAll("\\\\sqrt\\{([^{}]+)\\}","√($1)");
    }
}
