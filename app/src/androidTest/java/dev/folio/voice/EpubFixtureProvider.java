package dev.folio.voice;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** Test-only, framework-only provider. Contains no user documents or private files. */
public final class EpubFixtureProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    private boolean pdf(Uri uri){return uri.getLastPathSegment().startsWith("Mixed-");}
    @Override public String getType(Uri uri) { return pdf(uri)?"application/pdf":"application/epub+zip"; }
    @Override public Cursor query(Uri uri,String[] p,String s,String[] a,String sort) {
        MatrixCursor result=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
        result.addRow(new Object[]{pdf(uri)?"fixture.pdf":"fixture.epub"});return result;
    }
    @Override public Uri insert(Uri uri,ContentValues v){return null;}
    @Override public int delete(Uri uri,String s,String[] a){return 0;}
    @Override public int update(Uri uri,ContentValues v,String s,String[] a){return 0;}
    private static void entry(ZipOutputStream z,String name,byte[] data)throws IOException {
        z.putNextEntry(new ZipEntry(name));z.write(data);z.closeEntry();
    }
    private static void text(ZipOutputStream z,String name,String data)throws IOException {
        entry(z,name,data.getBytes(StandardCharsets.UTF_8));
    }
    private ParcelFileDescriptor mixedPdf(String key)throws FileNotFoundException {
        File file=new File(getContext().getCacheDir(),key+".pdf");
        android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(24);
        android.graphics.pdf.PdfDocument pdf=new android.graphics.pdf.PdfDocument();
        try(FileOutputStream stream=new FileOutputStream(file)){
            Bitmap image=Bitmap.createBitmap(600,200,Bitmap.Config.ARGB_8888);
            image.eraseColor(android.graphics.Color.WHITE);
            new android.graphics.Canvas(image).drawText("Scanned mountain river",40,100,paint);
            for(int i=1;i<=122;i++){
                android.graphics.pdf.PdfDocument.Page page=pdf.startPage(
                    new android.graphics.pdf.PdfDocument.PageInfo.Builder(600,800,i).create());
                if(i==61 || i==62)page.getCanvas().drawBitmap(image,0,0,null);
                else page.getCanvas().drawText("Printed river page "+i,40,100,paint);
                pdf.finishPage(page);
            }
            pdf.writeTo(stream);
            image.recycle();
        }catch(IOException e){throw new FileNotFoundException(e.getMessage());}
        finally {pdf.close();}
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException {
        String key=uri.getLastPathSegment().replaceAll("[^A-Za-z0-9-]","");
        if(pdf(uri))return mixedPdf(key);
        File file=new File(getContext().getCacheDir(),key+".epub");
        try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(file))){
            byte[] mime="application/epub+zip".getBytes(StandardCharsets.US_ASCII);
            CRC32 crc=new CRC32();crc.update(mime);
            ZipEntry first=new ZipEntry("mimetype");first.setMethod(ZipEntry.STORED);
            first.setSize(mime.length);first.setCompressedSize(mime.length);first.setCrc(crc.getValue());
            z.putNextEntry(first);z.write(mime);z.closeEntry();
            text(z,"META-INF/container.xml","<container xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");
            text(z,"book.opf","<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"id\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"id\">"+key+"</dc:identifier><dc:title>Fixture "+key+"</dc:title><dc:creator>Folio test</dc:creator><dc:language>en-US</dc:language><meta property=\"dcterms:modified\">2026-12-16T00:00:00Z</meta></metadata><manifest><item id=\"cover\" href=\"cover.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/><item id=\"one\" href=\"one.xhtml\" media-type=\"application/xhtml+xml\"/><item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/></manifest><spine><itemref idref=\"one\"/></spine></package>");
            if(key.startsWith("Long-")){
                StringBuilder chapter=new StringBuilder("<html><body><h1>Long reading</h1>");
                for(int i=0;i<3600;i++) chapter.append("<p>The quiet river passes the trees on the way to the sea.</p>");
                text(z,"one.xhtml",chapter.append("</body></html>").toString());
            } else text(z,"one.xhtml","<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>Generated chapter</title></head><body><h1>Generated chapter</h1><p>This is the first test sentence. This is another sentence. The last sentence ends the test.</p></body></html>");
            text(z,"nav.xhtml","<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\"><head><title>Contents</title></head><body><nav epub:type=\"toc\"><ol><li><a href=\"one.xhtml\">Generated chapter</a></li></ol></nav></body></html>");
            Bitmap cover=Bitmap.createBitmap(1600,2400,Bitmap.Config.ARGB_8888);
            ByteArrayOutputStream data=new ByteArrayOutputStream();cover.compress(Bitmap.CompressFormat.JPEG,80,data);cover.recycle();
            entry(z,"cover.jpg",data.toByteArray());
        }catch(IOException e){throw new FileNotFoundException(e.getMessage());}
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
