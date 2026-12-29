import { useEffect, useState } from "react";
import {
  ChevronRightIcon,
  FileIcon,
  FolderIcon,
  FolderPlusIcon,
  LayersIcon,
  MoreHorizontalIcon,
  PencilIcon,
  PlusIcon,
  RefreshCwIcon,
  SearchIcon,
  Trash2Icon,
  XIcon,
} from "lucide-react";
import { cn } from "cn";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from "@/components/ui/collapsible";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import {
  InputGroup,
  InputGroupAddon,
  InputGroupButton,
  InputGroupInput,
} from "@/components/ui/input-group";
import { Skeleton } from "@/components/ui/skeleton";
import { useTopicsQuery } from "@/features/topics/hooks/use-topics-queries";
import type { TopicNode } from "@/features/topics/types/topic";

export interface TopicTreePanelProps {
  selectedTopicId: string | null;
  onSelectTopic: (topicId: string | null) => void;
  onCreateSubject: () => void;
  onAddSubtopic: (parentTopic: TopicNode) => void;
  onEditTopic: (topic: TopicNode) => void;
  onDeleteTopic: (topic: TopicNode) => void;
  className?: string;
}

export function TopicTreePanel({
  selectedTopicId,
  onSelectTopic,
  onCreateSubject,
  onAddSubtopic,
  onEditTopic,
  onDeleteTopic,
  className,
}: TopicTreePanelProps) {
  const [searchInput, setSearchInput] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [expandedIds, setExpandedIds] = useState<Record<string, boolean>>({});

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(searchInput.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  const topicsQuery = useTopicsQuery(debouncedSearch);
  const roots = topicsQuery.data?.roots ?? [];
  const isSearching = debouncedSearch.length > 0;

  const isExpanded = (root: TopicNode) => {
    if (isSearching) {
      return true;
    }
    if (expandedIds[root.id] !== undefined) {
      return expandedIds[root.id];
    }
    return true;
  };

  const setExpanded = (topicId: string, open: boolean) => {
    setExpandedIds((prev) => ({ ...prev, [topicId]: open }));
  };

  return (
    <Card
      className={cn(
        "flex h-full flex-col rounded-2xl border-border/80 bg-card/90 shadow-xs",
        className,
      )}
    >
      <CardHeader className="flex flex-row items-center justify-between gap-2 space-y-0 border-b border-border/70 px-4">
        <div className="min-w-0">
          <CardTitle className="text-sm font-semibold tracking-tight">
            Topics
          </CardTitle>
        </div>
        <Button
          type="button"
          size="xs"
          variant="outline"
          className="h-7 gap-1 rounded-lg px-2 text-xs"
          onClick={onCreateSubject}
        >
          <FolderPlusIcon className="size-3.5" />
          Subject
        </Button>
      </CardHeader>

      <CardContent className="flex flex-1 flex-col gap-3 p-3">
        <InputGroup className="h-8 rounded-xl">
          <InputGroupAddon align="inline-start">
            <SearchIcon className="size-3.5 text-muted-foreground" />
          </InputGroupAddon>
          <InputGroupInput
            value={searchInput}
            onChange={(event) => setSearchInput(event.target.value)}
            placeholder="Filter topics..."
            aria-label="Filter topics"
            className="text-xs"
          />
          {searchInput && (
            <InputGroupAddon align="inline-end">
              <InputGroupButton
                size="icon-xs"
                aria-label="Clear topic filter"
                onClick={() => {
                  setSearchInput("");
                  setDebouncedSearch("");
                }}
              >
                <XIcon />
              </InputGroupButton>
            </InputGroupAddon>
          )}
        </InputGroup>

        <div className="flex flex-1 flex-col gap-0.5 text-sm">
          <Button
            type="button"
            variant="ghost"
            size="sm"
            aria-current={selectedTopicId === null ? "true" : undefined}
            className={cn(
              "w-full justify-start gap-2 rounded-xl px-2.5 font-normal",
              selectedTopicId === null &&
                "bg-accent font-medium text-accent-foreground",
            )}
            onClick={() => onSelectTopic(null)}
          >
            <LayersIcon className="size-4 shrink-0 text-primary" />
            <span className="truncate">All Topics</span>
          </Button>

          {topicsQuery.isLoading ? (
            <div className="mt-2 space-y-2 px-1">
              <Skeleton className="h-8 w-full rounded-xl" />
              <Skeleton className="ml-4 h-7 w-[85%] rounded-xl" />
              <Skeleton className="h-8 w-full rounded-xl" />
            </div>
          ) : topicsQuery.isError ? (
            <div className="mt-2 rounded-xl border border-border/80 bg-muted/40 p-3 text-center">
              <p className="text-xs text-muted-foreground">
                Failed to load topics.
              </p>
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="mt-2 gap-1 rounded-lg"
                onClick={() => void topicsQuery.refetch()}
              >
                <RefreshCwIcon className="size-3" />
                Retry
              </Button>
            </div>
          ) : roots.length === 0 ? (
            <div className="mt-2 rounded-xl border border-dashed border-border/80 px-3 py-5 text-center">
              <p className="text-xs text-muted-foreground">
                {isSearching
                  ? "No topics match your search."
                  : "No subjects created yet."}
              </p>
              {!isSearching && (
                <Button
                  type="button"
                  variant="outline"
                  size="xs"
                  className="mt-2.5 gap-1 rounded-lg"
                  onClick={onCreateSubject}
                >
                  <PlusIcon className="size-3" />
                  Create subject
                </Button>
              )}
            </div>
          ) : (
            <div className="mt-1 flex flex-col gap-0.5">
              {roots.map((root) => (
                <TopicSubjectBranch
                  key={root.id}
                  root={root}
                  open={isExpanded(root)}
                  selectedTopicId={selectedTopicId}
                  onOpenChange={(nextOpen) => setExpanded(root.id, nextOpen)}
                  onSelectTopic={onSelectTopic}
                  onAddSubtopic={onAddSubtopic}
                  onEditTopic={onEditTopic}
                  onDeleteTopic={onDeleteTopic}
                />
              ))}
            </div>
          )}
        </div>
      </CardContent>
    </Card>
  );
}

interface TopicSubjectBranchProps {
  root: TopicNode;
  open: boolean;
  selectedTopicId: string | null;
  onOpenChange: (open: boolean) => void;
  onSelectTopic: (topicId: string | null) => void;
  onAddSubtopic: (parentTopic: TopicNode) => void;
  onEditTopic: (topic: TopicNode) => void;
  onDeleteTopic: (topic: TopicNode) => void;
}

function TopicSubjectBranch({
  root,
  open,
  selectedTopicId,
  onOpenChange,
  onSelectTopic,
  onAddSubtopic,
  onEditTopic,
  onDeleteTopic,
}: TopicSubjectBranchProps) {
  const hasChildren = root.children.length > 0;
  const isSelected = selectedTopicId === root.id;

  return (
    <Collapsible open={open} onOpenChange={onOpenChange}>
      <div className="group/topic-row flex items-center gap-0.5">
        <CollapsibleTrigger
          render={
            <Button
              type="button"
              variant="ghost"
              size="icon-xs"
              aria-label={`Toggle ${root.name}`}
              className="size-6 shrink-0 rounded-lg text-muted-foreground hover:bg-muted"
            />
          }
        >
          <ChevronRightIcon
            className={cn(
              "size-3.5 transition-transform",
              open && "rotate-90",
              !hasChildren && "opacity-35",
            )}
          />
        </CollapsibleTrigger>

        <Button
          type="button"
          variant="ghost"
          size="sm"
          aria-current={isSelected ? "true" : undefined}
          onClick={() => {
            onSelectTopic(root.id);
            if (hasChildren && !open) {
              onOpenChange(true);
            }
          }}
          className={cn(
            "min-w-0 flex-1 justify-start gap-2 rounded-xl px-2 font-normal",
            isSelected && "bg-accent font-medium text-accent-foreground",
          )}
        >
          <FolderIcon className="size-4 shrink-0 text-muted-foreground" />
          <span className="truncate">{root.name}</span>
          {hasChildren && (
            <Badge
              variant="secondary"
              className="ml-auto h-4 px-1.5 text-[10px] font-normal tabular-nums"
            >
              {root.children.length}
            </Badge>
          )}
        </Button>

        <TopicNodeMenu
          topic={root}
          canAddSubtopic
          onAddSubtopic={() => onAddSubtopic(root)}
          onEdit={() => onEditTopic(root)}
          onDelete={() => onDeleteTopic(root)}
        />
      </div>

      {hasChildren && (
        <CollapsibleContent>
          <div className="mt-0.5 ml-4 flex flex-col gap-0.5 border-l border-border/60 pl-2">
            {root.children.map((child) => {
              const childSelected = selectedTopicId === child.id;
              return (
                <div
                  key={child.id}
                  className="group/topic-row flex items-center gap-0.5"
                >
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    aria-current={childSelected ? "true" : undefined}
                    onClick={() => onSelectTopic(child.id)}
                    className={cn(
                      "min-w-0 flex-1 justify-start gap-2 rounded-xl px-2 font-normal",
                      childSelected &&
                        "bg-accent font-medium text-accent-foreground",
                    )}
                  >
                    <FileIcon className="size-3.5 shrink-0 text-muted-foreground" />
                    <span className="truncate">{child.name}</span>
                  </Button>

                  <TopicNodeMenu
                    topic={child}
                    canAddSubtopic={false}
                    onEdit={() => onEditTopic(child)}
                    onDelete={() => onDeleteTopic(child)}
                  />
                </div>
              );
            })}
          </div>
        </CollapsibleContent>
      )}
    </Collapsible>
  );
}

function TopicNodeMenu({
  topic,
  canAddSubtopic,
  onAddSubtopic,
  onEdit,
  onDelete,
}: {
  topic: TopicNode;
  canAddSubtopic: boolean;
  onAddSubtopic?: () => void;
  onEdit: () => void;
  onDelete: () => void;
}) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        render={
          <Button
            type="button"
            variant="ghost"
            size="icon-xs"
            aria-label={`Actions for ${topic.name}`}
            className="size-6 shrink-0 rounded-lg text-muted-foreground opacity-80 transition-opacity hover:opacity-100 focus-visible:opacity-100 sm:opacity-0 sm:group-hover/topic-row:opacity-100"
          />
        }
      >
        <MoreHorizontalIcon className="size-3.5" />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-40">
        {canAddSubtopic && onAddSubtopic && (
          <DropdownMenuItem onClick={onAddSubtopic}>
            <PlusIcon />
            Add subtopic
          </DropdownMenuItem>
        )}
        <DropdownMenuItem onClick={onEdit}>
          <PencilIcon />
          Edit
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem variant="destructive" onClick={onDelete}>
          <Trash2Icon />
          Delete
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
