package burn;

import java.util.*;

/** Original CSV fields, in canonical order. File headers may be reordered. */
public final class FeatureSchema {
    public enum Type { INTEGER, DECIMAL, CATEGORICAL }

    public record Definition(String name, Type type, int min, int max, List<String> categories,
                             boolean predictor, boolean matching, boolean editable) {
        public Definition {
            categories = List.copyOf(categories);
        }

        Object parse(String text) {
            if (type == Type.CATEGORICAL) {
                if (!categories.contains(text)) throw new IllegalArgumentException("unknown category");
                return text;
            }
            // CSV exports may represent integral quantities as 18.0.
            var number = new java.math.BigDecimal(text);
            if (number.compareTo(java.math.BigDecimal.valueOf(min)) < 0 ||
                    number.compareTo(java.math.BigDecimal.valueOf(max)) > 0) {
                throw new IllegalArgumentException("outside " + min + " to " + max);
            }
            if (type == Type.INTEGER) return number.intValueExact();
            return number.doubleValue();
        }
    }

    private final Map<String, Definition> fields = new LinkedHashMap<>();

    public FeatureSchema() {
        numeric("Person_ID", Type.INTEGER, 1, 50000, "");
        numeric("Age", Type.INTEGER, 18, 65, "PM");
        category("Gender", "P", "Female|Male|Other");
        category("Country", "P", "Australia|Brazil|Canada|China|Egypt|France|Germany|India|Indonesia|Italy|Japan|Malaysia|Mexico|Nigeria|Pakistan|Russia|Saudi Arabia|Singapore|South Africa|South Korea|Spain|Turkey|United Arab Emirates|United Kingdom|United States");
        category("Occupation", "P", "Accountant|Business Owner|Chef|Civil Engineer|Data Scientist|Designer|Doctor|Farmer|Freelancer|HR Specialist|Lawyer|Marketing Manager|Nurse|Pilot|Police Officer|Researcher|Sales Executive|Software Engineer|Student|Teacher");
        category("Education_Level", "PM", "Bachelor|Diploma|High School|Master|PhD");
        category("Employment_Status", "PM", "Employed|Self-Employed|Student|Unemployed");
        numeric("Monthly_Income_USD", Type.INTEGER, 500, 12000, "PM");
        numeric("Work_Hours_Per_Week", Type.INTEGER, 20, 70, "PME");
        category("Remote_Work", "PM", "Hybrid|No|Yes");
        numeric("Job_Satisfaction", Type.INTEGER, 1, 10, "PM");
        numeric("Work_Life_Balance", Type.INTEGER, 1, 10, "PM");
        numeric("Sleep_Hours", Type.DECIMAL, 4, 10, "PME");
        category("Sleep_Quality", "PM", "Average|Excellent|Good|Poor");
        category("Stress_Level", "PM", "High|Low|Moderate");
        numeric("Anxiety_Score", Type.INTEGER, 0, 100, "PM");
        numeric("Depression_Score", Type.INTEGER, 0, 100, "PM");
        numeric("Mood_Score", Type.INTEGER, 0, 100, "PM");
        numeric("Emotional_Stability", Type.INTEGER, 0, 100, "P");
        numeric("Physical_Activity_Hours", Type.DECIMAL, 0, 10, "PE");
        category("Exercise_Frequency", "P", "Daily|Never|Rarely|Weekly");
        numeric("Meditation_Minutes", Type.INTEGER, 0, 60, "PE");
        numeric("Screen_Time_Hours", Type.DECIMAL, 2, 14, "PE");
        numeric("Social_Media_Hours", Type.DECIMAL, 0, 8, "PE");
        numeric("Gaming_Hours", Type.DECIMAL, 0, 6, "PE");
        numeric("Coffee_Cups_Per_Day", Type.INTEGER, 0, 8, "PE");
        category("Alcohol_Consumption", "P", "No|Yes");
        category("Smoking", "P", "No|Yes");
        category("Healthy_Diet", "P", "No|Yes");
        category("Chronic_Stress", "P", "No|Yes");
        category("Family_History_Mental_Illness", "", "No|Yes");
        category("Therapy_Attendance", "", "No|Yes");
        category("Support_System", "P", "Average|Excellent|Good|Poor");
        numeric("Life_Satisfaction", Type.INTEGER, 1, 10, "P");
        numeric("Productivity_Score", Type.INTEGER, 0, 100, "P");
        numeric("Absenteeism_Days", Type.INTEGER, 0, 30, "");
        numeric("Burnout_Score", Type.INTEGER, 0, 100, "");
        category("Mental_Health_Status", "", "Critical|Healthy|Needs Attention");
        category("AI_Wellness_Recommendation", "", "Improve Sleep|Increase Physical Activity|Maintain Healthy Routine|Practice Mindfulness|Reduce Workload|Seek Professional Support|Take Regular Breaks");
        category("Burnout_Risk", "", "High|Low|Moderate");
    }

    private void numeric(String name, Type type, int min, int max, String roles) {
        add(name, type, min, max, List.of(), roles);
    }

    private void category(String name, String roles, String categories) {
        add(name, Type.CATEGORICAL, 0, 0, List.of(categories.split("\\|")), roles);
    }

    private void add(String name, Type type, int min, int max, List<String> categories, String roles) {
        fields.put(name, new Definition(name, type, min, max, categories,
                roles.contains("P"), roles.contains("M"), roles.contains("E")));
    }

    public List<String> headers() { return List.copyOf(fields.keySet()); }
    public Definition getDefinition(String field) { return fields.get(field); }
    public boolean validateHeaders(List<String> headers) {
        return headers.size() == fields.size() && fields.keySet().equals(new HashSet<>(headers));
    }

    private List<String> select(java.util.function.Predicate<Definition> predicate) {
        return fields.values().stream().filter(predicate).map(Definition::name).toList();
    }
    public List<String> getPredictionFeatures() { return select(Definition::predictor); }
    public List<String> getMatchingFeatures() { return select(Definition::matching); }
    public List<String> getEditableFeatures() { return select(Definition::editable); }
    public String mapOccupation(String title) {
        return (String) getDefinition("Occupation").parse(title);
    }

    public boolean isValidValue(String field, Object value) {
        Definition def = fields.get(field);
        if (def == null || value == null) return false;
        try {
            def.parse(value.toString());
            return true;
        } catch (IllegalArgumentException | ArithmeticException ex) {
            return false;
        }
    }
}
