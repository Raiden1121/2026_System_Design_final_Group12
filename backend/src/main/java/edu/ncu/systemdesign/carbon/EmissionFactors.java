package edu.ncu.systemdesign.carbon;

import java.util.List;

public interface EmissionFactors {
    List<EmissionCategory> categories();
    Double coefficient(int ccId);
}
