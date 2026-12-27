package com.ebay.cloud.reparo.scheduler;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;

import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;

public class DateUtils {
	
    public static XMLGregorianCalendar toXMLGregorianCalendar(GregorianCalendar calendar) {
        if(calendar == null) {
            return null;
        }
    	
        XMLGregorianCalendar  xmlCal = null;
        try {
            xmlCal = DatatypeFactory.newInstance().newXMLGregorianCalendar(calendar);
        } catch (Exception e) {
            xmlCal = null;
        }
        return xmlCal;
    }
   
    public static XMLGregorianCalendar toXMLGregorianCalendar(Calendar calendar) {
        XMLGregorianCalendar  xmlCal = null;
        if ( calendar != null ) {
            xmlCal = dateToXMLGregorianCalendar(calendar.getTime());
        }
       
        return xmlCal;
    }
   
    public static GregorianCalendar toCalendar(XMLGregorianCalendar calendar) {
        GregorianCalendar cal = null;
        if ( calendar != null ) {
            cal = calendar.toGregorianCalendar();
        }
        return cal;
    } 
   
    public static XMLGregorianCalendar dateToXMLGregorianCalendar(Date date) {  
        if(date == null) {
            return null;
        }
       
        GregorianCalendar gc = (GregorianCalendar) GregorianCalendar.getInstance();
        gc.setTime(date);
       
        return toXMLGregorianCalendar(gc);
    }
    
    public static XMLGregorianCalendar now() {
    	return dateToXMLGregorianCalendar(new Date());
    }
}
