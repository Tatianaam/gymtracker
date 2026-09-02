import { render, screen } from '@testing-library/react';
import SetLogger from './SetLogger.js';
import { dedupeExecutionHistory, serializeWorkoutExercise } from '../workoutStorage.js';

test('preserves imported sets when saving a workout', () => {
  const storedExercise = serializeWorkoutExercise({
    id: 'ex-1',
    name: 'Bench Press',
    url: '',
    sets: [
      { weight: 40, reps: 8, duration: 0, notes: '' },
      { weight: 50, reps: 6, duration: 0, notes: 'slow' },
    ],
    executionIds: ['exec-1'],
  });

  expect(storedExercise.sets).toHaveLength(2);
  expect(storedExercise.sets[0]).toMatchObject({ weight: 40, reps: 8, duration: 0, notes: '' });
  expect(storedExercise.executionIds).toEqual(['exec-1']);
});

test('deduplicates duplicate previous execution entries', () => {
  const history = [
    {
      exerciseName: 'Bench Press',
      sets: [
        { weight: 100, reps: 8, duration: 0, notes: '' },
        { weight: 100, reps: 6, duration: 0, notes: '' },
      ],
      completedAt: new Date('2026-01-01T10:00:00Z'),
    },
    {
      exerciseName: 'Bench Press',
      sets: [
        { weight: 100, reps: 8, duration: 0, notes: '' },
        { weight: 100, reps: 6, duration: 0, notes: '' },
      ],
      completedAt: new Date('2026-01-01T10:00:00Z'),
    },
    {
      exerciseName: 'Bench Press',
      sets: [
        { weight: 90, reps: 10, duration: 0, notes: '' },
      ],
      completedAt: new Date('2026-01-01T09:00:00Z'),
    },
  ];

  expect(dedupeExecutionHistory(history)).toHaveLength(2);
});

test('hides the timer when the workout is complete', () => {
  render(
    <SetLogger
      set={{ weight: 0, reps: 0, duration: 0, notes: '' }}
      setIndex={0}
      exerciseIndex={0}
      onUpdate={jest.fn()}
      onDelete={jest.fn()}
      onFinishSet={jest.fn()}
      isExecuting
      isCurrentSet
      setId="set-0-0"
      startTimer
      isWorkoutComplete
    />
  );

  expect(screen.queryByText(/Timer/i)).not.toBeInTheDocument();
});

test('shows all sets from the latest and previous workouts in separate rows', () => {
  render(
    <SetLogger
      set={{ weight: 0, reps: 0, duration: 0, notes: '' }}
      setIndex={0}
      exerciseIndex={0}
      onUpdate={jest.fn()}
      onDelete={jest.fn()}
      onFinishSet={jest.fn()}
      isExecuting
      isCurrentSet
      setId="set-0-0"
      lastExecutionSets={[
        {
          label: 'Latest workout',
          sets: [
            { reps: 8, weight: 100 },
            { reps: 6, weight: 110 },
          ],
        },
        {
          label: 'Previous workout',
          sets: [
            { reps: 10, weight: 120 },
            { reps: 7, weight: 130 },
          ],
        },
      ]}
    />
  );

  expect(screen.getByText('Latest workout')).toBeInTheDocument();
  expect(screen.getByText('Previous workout')).toBeInTheDocument();
  expect(screen.getAllByText(/\d+ - \d+/)).toHaveLength(4);
});
