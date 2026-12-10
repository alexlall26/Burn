package burn;

import java.nio.file.*;
import java.util.*;
import static burn.ComputationalCases.*;

public final class PublicationCheck {
    public static void main(String[] args)throws Exception {
        Path csv=Path.of(args[0]), published=Path.of(args[1]);
        var repo=new ModelRepository();var model=repo.load(published);
        var data=new DatasetRepository().loadDataset(csv,schema).dataset().orElseThrow();
        var split=new DataPartitioner().splitDataset(data,.2,42);
        check(model.trainingReferences().rows().equals(split.train().rows()),"published training records");
        int correct=0;int[][] counts=new int[3][3];
        var encoded=model.encoder.encodeDataset(split.test());
        for(int i=0;i<encoded.labels().length;i++){
            var predicted=model.forest.predictBurnout(encoded.values()[i]).label();var actual=encoded.labels()[i];
            counts[actual.ordinal()][predicted.ordinal()]++;if(predicted==actual)correct++;
        }
        check(correct==8084&&encoded.labels().length==10000&&model.correct==correct&&model.evaluated==10000,"evaluation counts");
        check(Arrays.deepEquals(counts,new int[][]{{4447,627,0},{491,2190,275},{0,523,1447}}),"confusion");
        var tmp=Files.createTempDirectory("burn-publication-");var target=tmp.resolve("previous.burn");var invalid=tmp.resolve("input.csv");
        try{
            Files.copy(published,target);
            List<String> first;try(var lines=Files.lines(csv)){first=lines.limit(2).toList();}
            Files.write(invalid,first);
            try{PredictProfile.main(new String[]{"--save",invalid.toString(),target.toString()});throw new AssertionError("one row published");}
            catch(IllegalArgumentException ex){check(ex.getMessage().contains("partitions"),"partition error");}
            check(Files.mismatch(target,published)==-1,"one-row failure overwrote file");
            var lines=new ArrayList<String>();lines.add(first.get(0));var header=Arrays.asList(first.get(0).split(","));
            for(int i=0;i<15;i++){String[] r=first.get(1).split(",",-1);r[header.indexOf("Person_ID")]=""+(i+1);
                r[header.indexOf("Burnout_Risk")]=List.of("Low","Moderate","High").get(i/5);lines.add(String.join(",",r));}
            Files.write(invalid,lines);
            try{PredictProfile.main(new String[]{"--save",invalid.toString(),target.toString()});throw new AssertionError("weak model published");}
            catch(IllegalStateException ex){check("ACCURACY_NOT_MET".equals(ex.getMessage()),"accuracy error");}
            check(Files.mismatch(target,published)==-1,"weak model overwrote file");
            for(int count:new int[]{7999,8000,8001}){
                try{
                    repo.save(target,new ModelBundle(UUID.randomUUID(),model.encoder,model.forest,model.trainingReferences(),count,10000));
                    check(count>=8000&&repo.load(target).correct==count,"threshold pass");
                }catch(IllegalArgumentException ex){check(count==7999&&"ACCURACY_NOT_MET".equals(ex.getMessage())&&Files.mismatch(target,published)==-1,"threshold failure");}
            }
        }finally{Files.deleteIfExists(invalid);Files.deleteIfExists(target);Files.deleteIfExists(tmp);}
        System.out.println("PASS ST-01: published production model, independent counts, failed writes preserve previous model, 7999/8000/8001 boundaries");
    }
}
