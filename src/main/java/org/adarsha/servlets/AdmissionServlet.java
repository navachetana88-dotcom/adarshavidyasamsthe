package org.adarsha.servlets;
import org.adarsha.utils.*; import java.io.*; import java.math.*; import java.sql.*; import java.time.*; import java.time.format.DateTimeParseException; import java.util.*; import jakarta.servlet.annotation.WebServlet; import jakarta.servlet.http.*;
@WebServlet("/api/admissions")
public class AdmissionServlet extends HttpServlet {
 private static final Map<String,Set<String>> VALID_COURSES=Map.of(
  "Navachethana Convent",Set.of("Play Group","LKG","UKG","Class 1","Class 2","Class 3","Class 4","Class 5","Class 6","Class 7","Class 8","Class 9","Class 10"),
  "SLG PU College",Set.of("1st PUC Science","1st PUC Commerce","2nd PUC Science","2nd PUC Commerce"));
 protected void doPost(HttpServletRequest req,HttpServletResponse res)throws IOException{
  try{
   Map<String,String> m=Json.readObject(req.getReader());
   String student=val(m,"studentName"), guardian=val(m,"guardianName"), mobile=val(m,"mobile"), institution=val(m,"institution"), course=val(m,"course");
   if(student.isBlank()||guardian.isBlank()||mobile.replaceAll("\\D","").length()<10||!VALID_COURSES.getOrDefault(institution,Set.of()).contains(course)||!"true".equals(m.get("privacyConsent"))){Json.send(res,400,"{\"message\":\"Please check required fields and privacy consent.\"}");return;}
   String subjectCombination=val(m,"subjectCombination"), mediumOfInstruction=val(m,"mediumOfInstruction");
   if("SLG PU College".equals(institution)){
    Set<String> combinations=course.endsWith("Science")?Set.of("PCMB","PCMC"):Set.of("EBAS","EBAC");
    if(!combinations.contains(subjectCombination)||!Set.of("Kannada","Hindi").contains(mediumOfInstruction)){
     Json.send(res,400,"{\"message\":\"Choose a valid subject combination and medium of instruction.\"}");return;
    }
   }else if(!subjectCombination.isBlank()||!mediumOfInstruction.isBlank()){
    Json.send(res,400,"{\"message\":\"Subject combination and medium of instruction are only available for SLG PU College.\"}");return;
   }
   String email=val(m,"email"); if(!email.isBlank()&&!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")){Json.send(res,400,"{\"message\":\"Please provide a valid email address.\"}");return;}
   String gender=val(m,"gender");
   if(!Set.of("Female","Male","Other").contains(gender)){Json.send(res,400,"{\"message\":\"Please choose a valid gender.\"}");return;}
   LocalDate dateOfBirth;
   try{dateOfBirth=LocalDate.parse(val(m,"dateOfBirth"));}catch(DateTimeParseException e){Json.send(res,400,"{\"message\":\"Please provide a valid date of birth.\"}");return;}
   if(dateOfBirth.isAfter(LocalDate.now())){Json.send(res,400,"{\"message\":\"Date of birth cannot be in the future.\"}");return;}
   BigDecimal percentage=null;
   if("SLG PU College".equals(institution)){
    String pct=val(m,"sslcPercentage");
    if(pct.isBlank()){Json.send(res,400,"{\"message\":\"Please enter your 10th percentage.\"}");return;}
    try{percentage=new BigDecimal(pct).setScale(2,RoundingMode.UNNECESSARY);}catch(NumberFormatException|ArithmeticException e){Json.send(res,400,"{\"message\":\"Enter a 10th percentage from 0 to 100, using up to two decimal places.\"}");return;}
    if(percentage.compareTo(BigDecimal.ZERO)<0||percentage.compareTo(new BigDecimal("100"))>0){Json.send(res,400,"{\"message\":\"Enter a 10th percentage from 0 to 100, using up to two decimal places.\"}");return;}
   }
   String state=val(m,"state"), district=val(m,"district");
   if(state.length()>100||district.length()>100){Json.send(res,400,"{\"message\":\"State and district must be 100 characters or fewer.\"}");return;}
   String ref="AVS-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);
   try(Connection c=Db.getConnection()){
    long iid; try(PreparedStatement p=c.prepareStatement("SELECT id FROM institutions WHERE slug=?")){p.setString(1,"Navachethana Convent".equals(institution)?"navachethana":"slg-pu-college");try(ResultSet r=p.executeQuery()){if(!r.next())throw new SQLException("Institution not configured");iid=r.getLong(1);}}
    String sql="INSERT INTO admission_enquiries(reference_no,student_name,guardian_name,mobile,email,institution_id,course,subject_combination,medium_of_instruction,previous_institution,sslc_percentage,gender,date_of_birth,state,district,message,privacy_consent) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
    try(PreparedStatement p=c.prepareStatement(sql)){p.setString(1,ref);p.setString(2,student);p.setString(3,guardian);p.setString(4,mobile);p.setString(5,email.isBlank()?null:email);p.setLong(6,iid);p.setString(7,course);p.setString(8,subjectCombination.isBlank()?null:subjectCombination);p.setString(9,mediumOfInstruction.isBlank()?null:mediumOfInstruction);p.setString(10,val(m,"previousInstitution"));if(percentage==null)p.setNull(11,Types.DECIMAL);else p.setBigDecimal(11,percentage);p.setString(12,gender);p.setDate(13,java.sql.Date.valueOf(dateOfBirth));p.setString(14,state.isBlank()?null:state);p.setString(15,district.isBlank()?null:district);p.setString(16,val(m,"message"));p.setBoolean(17,true);p.executeUpdate();}
   }
   Json.send(res,201,"{\"message\":\"Enquiry received\",\"reference\":"+Json.quote(ref)+",\"detailsSaved\":true}");
  }catch(IllegalArgumentException e){Json.send(res,400,"{\"message\":\"Invalid percentage or field value.\"}");}catch(Exception e){getServletContext().log("Admission submission failed",e);Json.send(res,500,"{\"message\":\"We could not save your enquiry. Please contact the office.\"}");}
 }
 private String val(Map<String,String> m,String k){String s=m.getOrDefault(k,"").trim();return s.length()>2000?s.substring(0,2000):s;}
}
