package com.example.flightlog;

import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.time.LocalDate;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

final class WorkbookArchive {
    final Map<String,Integer> opening = new HashMap<>();
    final StringBuilder rows = new StringBuilder();
    private final int[][] balance = new int[2][4];
    static final String DETAIL = "xl/worksheets/sheet3.xml";
    final List<Flight> records = new ArrayList<>();

    static byte[] metadata(String name, byte[] input) {
        String xml = new String(input, java.nio.charset.StandardCharsets.UTF_8);
        if (name.equals("xl/workbook.xml"))
            xml = xml.replace("</sheets>", "<sheet name='База данных' sheetId='4' state='hidden' r:id='rIdFlightLog'/></sheets>");
        else if (name.equals("xl/_rels/workbook.xml.rels"))
            xml = xml.replace("</Relationships>", "<Relationship Id='rIdFlightLog' Type='http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet' Target='worksheets/sheet3.xml'/></Relationships>");
        else if (name.equals("[Content_Types].xml"))
            xml = xml.replace("</Types>", "<Override PartName='/xl/worksheets/sheet3.xml' ContentType='application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml'/></Types>");
        return xml.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void line(StringBuilder xml, String... values) {
        xml.append("<row>");
        for (String value : values)
            xml.append("<c t='inlineStr'><is><t>").append(value).append("</t></is></c>");
        xml.append("</row>");
    }

    static byte[] details(List<Flight> flights, int year) {
        StringBuilder xml = new StringBuilder("<worksheet xmlns='http://schemas.openxmlformats.org/spreadsheetml/2006/main'><sheetData>");
        line(xml,"Дата","Время суток","БП","Полёты","Минуты","Источник");
        for (Flight f : flights) {
            if (f.getDate().getYear()!=year) continue;
            boolean monthly = f.getId()==0;
            line(xml, monthly ? java.time.YearMonth.from(f.getDate()).toString() : f.getDate().toString(),
                    f.getType()==FlightType.DAY?"День":"Ночь",f.isBp()?"Да":"Нет",
                    Integer.toString(f.getFlightCount()),Integer.toString(f.getDurationMinutes()),
                    monthly?"Месяц":"Журнал");
        }
        return xml.append("</sheetData></worksheet>").toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private void restoreDetails(byte[] bytes,int year,int[][][] data) throws Exception {
        String xml = new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
        if (xml.contains("<!DOCTYPE")) throw new IOException();
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new StringReader(xml)));
        NodeList lines = doc.getElementsByTagName("row");
        if (lines.getLength()==0) throw new IOException();
        for (int i=1;i<lines.getLength();i++) {
            NodeList cells = ((Element)lines.item(i)).getElementsByTagName("t");
            if (cells.getLength()!=6) throw new IOException();
            String[] v = new String[6];
            for (int j=0;j<6;j++) v[j]=cells.item(j).getTextContent();
            boolean monthly = v[5].equals("Месяц");
            if ((!monthly && !v[5].equals("Журнал")) || !v[1].matches("День|Ночь") || !v[2].matches("Да|Нет")) throw new IOException();
            LocalDate date = LocalDate.parse(v[0]+(monthly?"-01":""));
            if (date.getYear()!=year || date.isAfter(LocalDate.now())) throw new IOException();
            int type = v[1].equals("День")?0:1;
            boolean bp = v[2].equals("Да");
            int count=Integer.parseInt(v[3]), minutes=Integer.parseInt(v[4]);
            Flight entry=new Flight(0,date,type==0?FlightType.DAY:FlightType.NIGHT,bp,count,minutes);
            for (int s=0;s<=(bp?1:0);s++) {
                int[] month=data[s][date.getMonthValue()];
                if ((month[type]-=minutes)<0 || (month[type+2]-=count)<0) throw new IOException();
            }
            if (monthly) rows.append(date).append(',').append(type).append(',').append(bp?1:0)
                    .append(',').append(count).append(',').append(minutes).append('\n');
            else records.add(entry);
        }
        for (int[][] sheet:data) for (int[] month:sheet) for (int n:month)
            if (n!=0) throw new IOException("Записи не совпадают с итогами");
    }

    private int previous;

    static Map<String,byte[]> parts(InputStream stream) throws IOException {
        Map<String,byte[]> result = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(stream)) {
            int remaining = 4000000;
            byte[] buf = new byte[8192];
            for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                for (int n; (n = zip.read(buf)) != -1;) {
                    remaining -= n;
                    if (remaining < 0) throw new IOException("Размер таблицы превышен");
                    data.write(buf, 0, n);
                }
                result.put(e.getName(), data.toByteArray());
            }
        }
        return result;
    }

    static boolean matches(Map<String,byte[]> template, Map<String,byte[]> file) {
        for (String key : new String[]{"xl/workbook.xml","xl/styles.xml","xl/sharedStrings.xml"}) {
            byte[] expected = template.get(key);
            if (key.equals("xl/workbook.xml") && file.containsKey(DETAIL)) {
                expected = metadata(key,expected);
                // Совместимость с экспортом версии 1.14.
                String protectedBook = new String(expected,java.nio.charset.StandardCharsets.UTF_8)
                        .replace("<bookViews>", "<workbookProtection workbookPassword='EB93' lockStructure='1'/><bookViews>");
                if (Arrays.equals(protectedBook.getBytes(java.nio.charset.StandardCharsets.UTF_8),file.get(key))) continue;
                // Версии 1.9–1.13 защищали структуру без пароля.
                String legacy = new String(expected, java.nio.charset.StandardCharsets.UTF_8)
                        .replace("<bookViews>", "<workbookProtection lockStructure='1'/><bookViews>");
                if (Arrays.equals(legacy.getBytes(java.nio.charset.StandardCharsets.UTF_8),file.get(key))) continue;
            }
            if (!Arrays.equals(expected,file.get(key))) return false;
        }
        return file.containsKey("xl/worksheets/sheet1.xml") && file.containsKey("xl/worksheets/sheet2.xml");
    }

    private static int[] read(byte[] xml, int year, int[][] monthly) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        if (new String(xml, java.nio.charset.StandardCharsets.UTF_8).contains("<!DOCTYPE")) throw new IOException();
        javax.xml.parsers.DocumentBuilder parser = factory.newDocumentBuilder();
        parser.setEntityResolver((pub,sys) -> { throw new org.xml.sax.SAXException(); });
        NodeList cells = parser.parse(new org.xml.sax.InputSource(new java.io.StringReader(new String(xml, java.nio.charset.StandardCharsets.UTF_8)))).getElementsByTagNameNS("*","c");
        Map<String,String> values = new HashMap<>();
        for (int i=0;i<cells.getLength();i++) {
            Element cell = (Element)cells.item(i);
            NodeList v = cell.getElementsByTagNameNS("*","v");
            if (v.getLength()>0) values.put(cell.getAttribute("r"), v.item(0).getTextContent());
        }
        int[] start = numbers(values,"KMPQ",3);
        for (int m=1;m<=12;m++) {
            if (values.containsKey("B"+(m+3))) {
                int[] data = numbers(values,"CDFG",m+3);
                if (data[0]+data[1]!=number(values,"B"+(m+3),true)
                        || data[2]+data[3]!=number(values,"E"+(m+3),false)) throw new IOException();
                monthly[m] = data;
            }
        }
        if (start[0]+start[1]!=number(values,"J3",true) || start[2]+start[3]!=number(values,"O3",false))
            throw new IOException();
        return start;
    }

    private static int number(Map<String,String> cells,String key,boolean time) throws IOException {
        if (!cells.containsKey(key)) throw new IOException("Нет значения "+key);
        double n = Double.parseDouble(cells.get(key)) * (time ? 1440 : 1);
        if (!Double.isFinite(n) || n<0 || n>100000000 || Math.abs(n-Math.round(n))>0.0001) throw new IOException();
        return (int)Math.round(n);
    }

    private static int[] numbers(Map<String,String> cells,String cols,int row) throws IOException {
        int[] data = new int[4];
        for (int i=0;i<4;i++) data[i]=number(cells,cols.charAt(i)+String.valueOf(row),i<2);
        return data;
    }

    void add(int year,Map<String,byte[]> file) throws Exception {
        if (year<1000 || year>LocalDate.now().getYear() || (previous!=0 && year!=previous+1)) throw new IOException();
        int[][][] data = new int[2][13][4];
        for (int s=0;s<2;s++) {
            int[] start = read(file.get("xl/worksheets/sheet"+(s+1)+".xml"),year,data[s]);
            if (previous==0) {
                opening.put("general_start_year",year);
                String prefix = s==0 ? "general_overall_" : "general_bp_";
                String[] keys = {"time_day","time_night","flights_day","flights_night"};
                for (int i=0;i<4;i++) opening.put(prefix+keys[i],start[i]);
                balance[s]=start;
            } else if (!Arrays.equals(balance[s],start)) throw new IOException("Итоги не совпадают");
            for (int m=1;m<=12;m++) for (int i=0;i<4;i++)
                balance[s][i]=Math.addExact(balance[s][i],data[s][m][i]);
        }
        if (file.containsKey(DETAIL)) {
            restoreDetails(file.get(DETAIL),year,data);
            previous=year;
            return;
        }
        for (int m=1;m<=12;m++) for (int type=0;type<2;type++) {
            for (int bp=0;bp<2;bp++) {
                int minutes=data[bp][m][type]-(bp==0?data[1][m][type]:0);
                int count=data[bp][m][type+2]-(bp==0?data[1][m][type+2]:0);
                if (count==0 && minutes==0) continue;
                LocalDate month=LocalDate.of(year,m,1);
                if (count<=0 || minutes<0 || month.isAfter(LocalDate.now())) throw new IOException();
                rows.append(month).append(',').append(type).append(',').append(bp)
                        .append(',').append(count).append(',').append(minutes).append('\n');
            }
        }
        previous=year;
    }

    // Первое число служит ключом месяца только для расчётов, в календарь не попадает.
    static void appendTo(List<Flight> reports,String rows) {
        if (rows.isEmpty()) return;
        for (String row:rows.split("\n")) {
            String[] v=row.split(",");
            reports.add(new Flight(0,LocalDate.parse(v[0]),v[1].equals("0")?FlightType.DAY:FlightType.NIGHT,
                    v[2].equals("1"),Integer.parseInt(v[3]),Integer.parseInt(v[4])));
        }
    }
}
