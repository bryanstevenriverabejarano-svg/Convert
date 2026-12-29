package salve.core.memory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MemorySubjectAnchorTest {
    @Test public void actualComparisonKeepsBothNames(){String s="Compara las monedas de los museos Terval y Lurien.";assertFalse(MemorySearchQuery.parse(s).terms().contains("lurien"));MemorySearchQuery q=MemorySearchQuery.contextual(s);assertEquals(Arrays.asList("terval","lurien"),q.anchors());assertTrue(q.terms().containsAll(Arrays.asList("terval","lurien","monedas")));assertTrue(q.terms().size()<=6);}
    @Test public void actualLateNameIsNotLost(){String s="Te he dicho el nombre de quien dirige el taller Zunera?";assertFalse(MemorySearchQuery.parse(s).terms().contains("zunera"));assertEquals("zunera",MemorySearchQuery.contextual(s).terms().get(0));}
    @Test public void lowercaseLateCueCanSurviveWithoutPretendingIdentity(){MemorySearchQuery q=MemorySearchQuery.contextual("de que color eran las monedas de la urna de terval y cuantas habia");assertTrue(q.terms().contains("terval"));assertTrue(q.anchors().isEmpty());}
    @Test public void operatorsRemainQuotedAndBounded(){MemorySearchQuery q=MemorySearchQuery.contextual("Orion NOT NEAR* (AND) \" :* foto Extra Lurien");assertFalse(q.anchors().contains("not"));assertFalse(q.anchors().contains("near"));assertFalse(q.anchors().contains("and"));assertFalse(q.exactExpression().contains("*"));assertTrue(q.terms().size()<=6);}
    @Test public void preservesTwoDifferentNamedSourcesAgainstFrequentGenericQuestions(){
        List<MemoryEvidenceRanker.Candidate> rows=new ArrayList<>();
        for(int i=1;i<=12;i++)rows.add(new MemoryEvidenceRanker.Candidate(i,"Compara las monedas de los museos Terval y Lurien?",100+i,1));
        rows.add(new MemoryEvidenceRanker.Candidate(20,"Terval tiene siete monedas azules en una urna de vidrio",20,0));
        rows.add(new MemoryEvidenceRanker.Candidate(21,"Lurien tiene cuatro monedas blancas en una bolsa de tela",21,0));
        MemorySearchQuery q=MemorySearchQuery.contextual("Compara las monedas de los museos Terval y Lurien.");
        List<Integer> selected=MemoryEvidenceRanker.rankExpanded(rows,q,4);
        assertEquals(Arrays.asList(20,21),selected.subList(0,2));assertEquals(4,selected.size());
    }
    @Test public void questionCanStillBeRetrievedWhenOnlySource(){MemorySearchQuery q=MemorySearchQuery.contextual("Que sabes de Terval?");assertEquals(Arrays.asList(1),MemoryEvidenceRanker.rankExpanded(Arrays.asList(new MemoryEvidenceRanker.Candidate(1,"Que sabemos de Terval?",1)),q,4));}
    @Test public void absentAnchorDoesNotDiscardOtherAssociations(){MemorySearchQuery q=MemorySearchQuery.contextual("Que color tenia el barco Norev?");List<Integer> selected=MemoryEvidenceRanker.rankExpanded(Arrays.asList(new MemoryEvidenceRanker.Candidate(1,"El barco amarillo cruza un lago",1)),q,4);assertEquals(Arrays.asList(1),selected);}
    @Test public void malformedAndGreetingRemainBounded(){assertTrue(MemorySearchQuery.contextual(null).isEmpty());assertTrue(MemorySearchQuery.contextual("Hola gracias").isEmpty());assertTrue(MemorySearchQuery.contextual("x".repeat(5000)).isEmpty());}
    private static salve.data.db.RecuerdoEntity row(int id,String text,long timestamp){salve.data.db.RecuerdoEntity r=new salve.data.db.RecuerdoEntity();r.id=id;r.frase=text;r.timestamp=timestamp;r.etiquetas="[]";return r;}
    @Test public void actualGroundingKeepsBothSourcesWithoutSuppressingSemanticAssociations(){
        List<salve.data.db.RecuerdoEntity> rows=new ArrayList<>();
        rows.add(row(20,"Terval tiene siete monedas azules en una urna de vidrio",20));
        rows.add(row(21,"Lurien tiene cuatro monedas blancas en una bolsa de tela",21));
        for(int i=1;i<=12;i++)rows.add(row(i,"Compara las monedas de los museos Terval y Lurien?",100+i));
        rows.add(row(30,"Las monedas antiguas servian para comercio e intercambio",30));
        salve.data.db.RecuerdoDao dao=(salve.data.db.RecuerdoDao)java.lang.reflect.Proxy.newProxyInstance(
                salve.data.db.RecuerdoDao.class.getClassLoader(),new Class<?>[]{salve.data.db.RecuerdoDao.class},(p,m,a)->{
            if(m.getName().equals("porIds"))return rows.stream().filter(r->((List<?>)a[0]).contains(r.id)).collect(java.util.stream.Collectors.toList());
            if(m.getName().equals("buscarIndice")||m.getName().equals("buscarIndiceAntiguos")){
                String q=(String)a[0];java.util.regex.Matcher terms=java.util.regex.Pattern.compile("\"([^\"]+)\"").matcher(q);
                List<String> words=new ArrayList<>();while(terms.find())words.add(terms.group(1));
                return rows.stream().filter(r->{String t=r.frase.toLowerCase(java.util.Locale.ROOT);return words.stream().allMatch(t::contains);})
                        .sorted(m.getName().equals("buscarIndiceAntiguos")?java.util.Comparator.comparingLong((salve.data.db.RecuerdoEntity r)->r.timestamp):java.util.Comparator.comparingLong((salve.data.db.RecuerdoEntity r)->r.timestamp).reversed()).limit((Integer)a[2]).collect(java.util.stream.Collectors.toList());
            }throw new UnsupportedOperationException(m.getName());
        });
        ConversationMemoryGrounding grounding=new ConversationMemoryGrounding(dao,null,null);
        grounding.setSemanticRecall((q,n)->Arrays.asList(30,1,2,3,4,5));
        ConversationMemoryGrounding.Result result=grounding.retrieve("Compara las monedas de los museos Terval y Lurien.",true);
        assertTrue(result.getContext().contains("siete monedas azules"));assertTrue(result.getContext().contains("cuatro monedas blancas"));
        assertTrue(result.emittedMemoryIdsForEvaluation().size()<=4);
        assertTrue(result.emittedMemoryIdsForEvaluation().contains(30)||result.emittedMemoryIdsForEvaluation().stream().anyMatch(i->i>=1&&i<=12));
    }
}
