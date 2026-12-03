package android.graphics; import java.awt.*; import java.awt.geom.*;
public class Canvas { Graphics2D g; java.util.ArrayDeque<AffineTransform> st=new java.util.ArrayDeque<>();
 public Canvas(Graphics2D g){this.g=g;g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);}
 public int save(){st.push(g.getTransform());return 0;} public void restore(){g.setTransform(st.pop());}
 public void translate(float x,float y){g.translate(x,y);} public void scale(float x,float y){g.scale(x,y);} public void scale(float x,float y,float px,float py){g.translate(px,py);g.scale(x,y);g.translate(-px,-py);}
 public void rotate(float d,float px,float py){g.rotate(Math.toRadians(d),px,py);}
 void paint(Shape s,Paint p){g.setColor(new java.awt.Color(p.color,true)); if(p.style==Paint.Style.STROKE){g.setStroke(new BasicStroke(p.width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.draw(s);} else g.fill(s);}
 public void drawOval(RectF r,Paint p){paint(new Ellipse2D.Float(r.left,r.top,r.right-r.left,r.bottom-r.top),p);}
 public void drawCircle(float x,float y,float r,Paint p){paint(new Ellipse2D.Float(x-r,y-r,2*r,2*r),p);}
 public void drawRect(float l,float t,float r,float b,Paint p){paint(new Rectangle2D.Float(l,t,r-l,b-t),p);}
 public void drawRoundRect(RectF r,float rx,float ry,Paint p){paint(new RoundRectangle2D.Float(r.left,r.top,r.right-r.left,r.bottom-r.top,2*rx,2*ry),p);}
 public void drawLine(float a,float b,float c,float d,Paint p){Paint q=new Paint(0);q.color=p.color;q.width=p.width;q.style=Paint.Style.STROKE;paint(new Line2D.Float(a,b,c,d),q);}
 public void drawPath(Path path,Paint p){paint(path.p,p);}
 public void drawArc(RectF r,float start,float sweep,boolean center,Paint p){paint(new Arc2D.Float(r.left,r.top,r.right-r.left,r.bottom-r.top,-start,-sweep,center?Arc2D.PIE:Arc2D.OPEN),p);}
}
