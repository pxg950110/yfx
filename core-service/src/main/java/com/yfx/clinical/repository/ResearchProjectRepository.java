package com.yfx.clinical.repository;

import com.yfx.clinical.entity.ResearchProject;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 临床科研项目数据访问仓库。
 */
public interface ResearchProjectRepository extends JpaRepository<ResearchProject, Long> {
}
